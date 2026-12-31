package com.azure.sync;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;

/** One-way copy. Never deletes anything in the destination. */
class Syncer {
    private static class Item {
        String id, name;
        boolean dir;
        long size;
    }

    private final ContentResolver cr;
    private final Uri src, dst;
    private int added, updated, same;
    private final List<String> failed = new ArrayList<>();

    Syncer(ContentResolver cr, Uri src, Uri dst) {
        this.cr = cr;
        this.src = src;
        this.dst = dst;
    }

    void run() throws IOException {
        walk(DocumentsContract.getTreeDocumentId(src),
                DocumentsContract.getTreeDocumentId(dst), "");
    }

    private List<Item> list(Uri tree, String id) throws IOException {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        String[] cols = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE};
        try (Cursor c = cr.query(children, cols, null, null, null)) {
            if (c == null) throw new IOException("Cannot read folder " + id);
            List<Item> items = new ArrayList<>();
            while (c.moveToNext()) {
                Item i = new Item();
                i.id = c.getString(0);
                i.name = c.getString(1);
                i.dir = Document.MIME_TYPE_DIR.equals(c.getString(2));
                i.size = c.isNull(3) ? -1 : c.getLong(3);
                items.add(i);
            }
            return items;
        }
    }

    private void walk(String srcId, String dstId, String path) throws IOException {
        // Android shared storage ignores letter case in names
        Map<String, Item> existing = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Item i : list(dst, dstId)) existing.put(i.name, i);

        for (Item s : list(src, srcId)) {
            String rel = path + s.name;
            try {
                Item d = existing.get(s.name);
                if (d != null && d.dir != s.dir) {
                    failed.add(rel + " (file/folder name clash)");
                } else if (s.dir) {
                    String target = d != null ? d.id : DocumentsContract.getDocumentId(
                            create(dstId, Document.MIME_TYPE_DIR, s.name));
                    walk(s.id, target, rel + "/");
                } else if (d == null) {
                    Uri made = create(dstId, "application/octet-stream", s.name);
                    try {
                        copy(s, made);
                    } catch (Exception e) {
                        DocumentsContract.deleteDocument(cr, made); // drop the partial new file
                        throw e;
                    }
                    added++;
                } else if (differs(s, d)) {
                    copy(s, DocumentsContract.buildDocumentUriUsingTree(dst, d.id));
                    updated++;
                } else {
                    same++;
                }
            } catch (Exception e) {
                failed.add(rel + " (" + e.getMessage() + ")");
            }
        }
    }

    private Uri create(String parentId, String mime, String name) throws IOException {
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(dst, parentId);
        Uri made = DocumentsContract.createDocument(cr, parent, mime, name);
        if (made == null) throw new IOException("Could not create " + name);
        return made;
    }

    private InputStream open(Uri tree, String id) throws IOException {
        InputStream in = cr.openInputStream(
                DocumentsContract.buildDocumentUriUsingTree(tree, id));
        if (in == null) throw new IOException("Cannot open file");
        return new BufferedInputStream(in, 65536);
    }

    /** Different size, or same size but any different byte. */
    private boolean differs(Item s, Item d) throws IOException {
        if (s.size >= 0 && d.size >= 0 && s.size != d.size) return true;
        try (InputStream a = open(src, s.id); InputStream b = open(dst, d.id)) {
            int x, y;
            do {
                x = a.read();
                y = b.read();
                if (x != y) return true;
            } while (x != -1);
            return false;
        }
    }

    private void copy(Item s, Uri target) throws IOException {
        try (InputStream in = open(src, s.id);
             OutputStream out = cr.openOutputStream(target, "wt")) {
            if (out == null) throw new IOException("Cannot write file");
            byte[] buffer = new byte[65536];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        }
    }

    String summary() {
        String text = added + " added, " + updated + " updated, " + same + " unchanged.";
        if (added + updated == 0 && failed.isEmpty()) text = "Nothing to copy. " + text;
        if (!failed.isEmpty())
            text += "\n\nFailed (" + failed.size() + "):\n" + String.join("\n", failed);
        return text;
    }
}
