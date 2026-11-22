package com.fileman.app;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

/**
 * Exposes shared storage as a documents provider. The picker screens hand out URIs from this provider,
 * so other apps get grants they can keep (persistable) and can browse a whole chosen folder, the same
 * way they do with the system Files app. A document id is the absolute path of the file.
 */
public class ExternalDocs extends DocumentsProvider {
    static final String AUTHORITY = BuildConfig.APPLICATION_ID + ".docs";
    private static final String ROOT_ID = "primary";

    private static final String[] ROOT_COLUMNS = {
            Root.COLUMN_ROOT_ID, Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_TITLE,
            Root.COLUMN_DOCUMENT_ID, Root.COLUMN_AVAILABLE_BYTES, Root.COLUMN_MIME_TYPES
    };
    private static final String[] DOC_COLUMNS = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS, Document.COLUMN_SIZE
    };

    /** Standard document id: "primary:Download/x.zip" (shared storage) or "<volume>:path" (card / USB). */
    static String docIdFor(File f) {
        String p = f.getAbsolutePath();
        String root = base().getAbsolutePath();
        if (p.equals(root)) return "primary:";
        if (p.startsWith(root + File.separator)) return "primary:" + p.substring(root.length() + 1);
        if (p.startsWith("/storage/")) {
            String rest = p.substring(9);
            int i = rest.indexOf('/');
            return i < 0 ? rest + ":" : rest.substring(0, i) + ":" + rest.substring(i + 1);
        }
        return p;
    }

    /** The file behind an id; ids written by older builds (an absolute path) still work. */
    static File fileOfId(String docId) {
        if (docId == null || docId.isEmpty()) return null;
        if (docId.startsWith("/")) return new File(docId);
        int i = docId.indexOf(':');
        if (i <= 0) return null;
        String vol = docId.substring(0, i);
        String rel = docId.substring(i + 1);
        File b = "primary".equals(vol) ? base() : new File("/storage/" + vol);
        return rel.isEmpty() ? b : new File(b, rel);
    }

    /** The file behind a document or tree link of this provider, read from the link itself. */
    static File fileOfUri(Uri u) {
        if (u == null || !AUTHORITY.equals(u.getAuthority())) return null;
        java.util.List<String> s = u.getPathSegments();
        if (s.size() >= 4 && "tree".equals(s.get(0)) && "document".equals(s.get(2))) return fileOfId(s.get(3));
        if (s.size() >= 2 && ("document".equals(s.get(0)) || "tree".equals(s.get(0)))) return fileOfId(s.get(1));
        return null;
    }

    static Uri documentUri(File f) {
        return android.provider.DocumentsContract.buildDocumentUri(AUTHORITY, docIdFor(f));
    }

    static Uri treeUri(File dir) {
        return android.provider.DocumentsContract.buildTreeDocumentUri(AUTHORITY, docIdFor(dir));
    }

    private static File base() {
        return Environment.getExternalStorageDirectory();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    /** The file behind a document id, refusing anything outside shared storage or inside private data. */
    private File fileFor(String docId) throws FileNotFoundException {
        File f = fileOfId(docId);
        if (f == null) throw new FileNotFoundException();
        try {
            String canon = f.getCanonicalPath();
            if (!insideVolume(canon)) throw new FileNotFoundException("outside storage");
            if (getContext() != null && !Safe.mayExpose(getContext(), f)) {
                throw new FileNotFoundException("private");
            }
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
        return f;
    }

    /** Shared storage of this user plus every mounted card or USB volume (a save may have been made there). */
    private boolean insideVolume(String canon) throws IOException {
        String root = base().getCanonicalPath();
        if (canon.equals(root) || canon.startsWith(root + File.separator)) return true;
        if (android.os.Build.VERSION.SDK_INT >= 30 && getContext() != null) {
            android.os.storage.StorageManager sm = (android.os.storage.StorageManager) getContext().getSystemService(android.content.Context.STORAGE_SERVICE);
            if (sm != null) {
                for (android.os.storage.StorageVolume v : sm.getStorageVolumes()) {
                    File d = v.getDirectory();
                    if (d == null) continue;
                    String r = d.getCanonicalPath();
                    if (canon.equals(r) || canon.startsWith(r + File.separator)) return true;
                }
            }
        }
        return false;
    }

    private void log(String what, Throwable e) {
        if (getContext() == null) return;
        String who = null;
        try {
            who = getCallingPackage();
        } catch (Throwable ignored) {
        }
        PickLog.add(getContext(), "provider " + what + " from " + who, e);
    }

    private static String mimeOf(File f) {
        if (f.isDirectory()) return Document.MIME_TYPE_DIR;
        String n = f.getName();
        int i = n.lastIndexOf('.');
        if (i >= 0 && i < n.length() - 1) {
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substring(i + 1).toLowerCase(Locale.ROOT));
            if (m != null) return m;
        }
        return "application/octet-stream";
    }

    private void addRow(MatrixCursor c, File f) {
        addRow(c, f, docIdFor(f));
    }

    private void addRow(MatrixCursor c, File f, String id) {
        int flags = 0;
        if (f.isDirectory()) {
            if (f.canWrite()) flags |= Document.FLAG_DIR_SUPPORTS_CREATE;
        } else if (f.canWrite()) {
            flags |= Document.FLAG_SUPPORTS_WRITE;
        }
        File parent = f.getParentFile();
        if (parent != null && parent.canWrite() && !f.equals(base())) {
            flags |= Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME;
        }
        String mime = mimeOf(f);
        MatrixCursor.RowBuilder b = c.newRow();
        b.add(Document.COLUMN_DOCUMENT_ID, id);
        b.add(Document.COLUMN_DISPLAY_NAME, f.equals(base()) ? getContext().getString(R.string.app_name) : f.getName());
        b.add(Document.COLUMN_SIZE, f.isFile() ? f.length() : null);
        b.add(Document.COLUMN_MIME_TYPE, mime);
        b.add(Document.COLUMN_LAST_MODIFIED, f.lastModified());
        b.add(Document.COLUMN_FLAGS, flags);
    }

    private static String[] cols(String[] projection, String[] all) {
        return projection != null ? projection : all;
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        // no roots on purpose: the provider is declared as a documents provider (so clients accept its links)
        // but system pickers never list it; the app's own picker screens hand out the links
        log("roots", null);
        return new MatrixCursor(cols(projection, ROOT_COLUMNS));
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
        log("query " + documentId, null);
        MatrixCursor c = new MatrixCursor(cols(projection, DOC_COLUMNS));
        File f = fileFor(documentId);
        if (!f.exists()) throw new FileNotFoundException();
        addRow(c, f, documentId);
        return c;
    }

    @Override
    public Cursor queryChildDocuments(String parentDocumentId, String[] projection, String sortOrder)
            throws FileNotFoundException {
        log("children " + parentDocumentId, null);
        MatrixCursor c = new MatrixCursor(cols(projection, DOC_COLUMNS));
        File dir = fileFor(parentDocumentId);
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File k : kids) {
                if (getContext() != null && !Safe.mayExpose(getContext(), k)) continue;
                addRow(c, k);
            }
        }
        return c;
    }

    @Override
    public ParcelFileDescriptor openDocument(String documentId, String mode, CancellationSignal signal)
            throws FileNotFoundException {
        log("open-start " + mode + " " + documentId, null);
        try {
            final File f = fileFor(documentId).getCanonicalFile();   // open the resolved path the check was made on
            int m = ParcelFileDescriptor.parseMode(mode);
            if ((m & ParcelFileDescriptor.MODE_WRITE_ONLY) != 0) {
                File parent = f.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) throw new FileNotFoundException("no folder");
                m |= ParcelFileDescriptor.MODE_CREATE;
            }
            ParcelFileDescriptor pfd = ParcelFileDescriptor.open(f, m);
            log("open " + mode + " " + f.getName() + " ok", null);
            return pfd;
        } catch (FileNotFoundException | RuntimeException e) {
            log("open " + mode + " FAILED " + documentId, e);
            throw e;
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    @Override
    public void removeDocument(String documentId, String parentDocumentId) throws FileNotFoundException {
        deleteDocument(documentId);
    }


    @Override
    public String createDocument(String parentDocumentId, String mimeType, String displayName)
            throws FileNotFoundException {
        log("create-start " + parentDocumentId + " name=" + displayName, null);
        File dir = fileFor(parentDocumentId);
        if (!dir.isDirectory()) throw new FileNotFoundException();
        String name = displayName == null ? "" : displayName.replace('/', '_').replaceAll("[\\p{Cntrl}]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) throw new FileNotFoundException();
        File out = uniqueIn(dir, name, Document.MIME_TYPE_DIR.equals(mimeType));
        try {
            if (Document.MIME_TYPE_DIR.equals(mimeType)) {
                if (!out.mkdir()) throw new FileNotFoundException();
            } else if (!out.createNewFile()) {
                throw new FileNotFoundException();
            }
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
        log("create " + out.getName() + " ok", null);
        return docIdFor(out);
    }

    /** A name that does not exist yet in the folder: "name (1).ext", "name (2).ext" and so on. */
    static File uniqueIn(File dir, String name, boolean folder) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = folder ? -1 : name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 1; n < 10000; n++) {
            f = new File(dir, stem + " (" + n + ")" + ext);
            if (!f.exists()) return f;
        }
        return f;
    }

    @Override
    public void deleteDocument(String documentId) throws FileNotFoundException {
        File f = fileFor(documentId);
        if (f.equals(base()) || !deleteTree(f)) throw new FileNotFoundException();
    }

    private static boolean isLink(File f) {
        try {
            File p = f.getParentFile();
            if (p == null) return false;
            return !new File(p.getCanonicalPath(), f.getName()).getPath().equals(f.getCanonicalPath());
        } catch (IOException e) {
            return true;
        }
    }

    private static boolean deleteTree(File f) {
        if (f.isDirectory() && !isLink(f)) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) if (!deleteTree(k)) return false;
        }
        return f.delete();
    }

    @Override
    public String renameDocument(String documentId, String displayName) throws FileNotFoundException {
        File f = fileFor(documentId);
        String name = displayName == null ? "" : displayName.replace('/', '_').replaceAll("[\\p{Cntrl}]", "_").trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..") || f.equals(base())) throw new FileNotFoundException();
        File to = new File(f.getParentFile(), name);
        if (to.exists() || !f.renameTo(to)) throw new FileNotFoundException();
        return docIdFor(to);
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String documentId) {
        try {
            File pf = fileOfId(parentDocumentId), df = fileOfId(documentId);
            if (pf == null || df == null) return false;
            String p = pf.getCanonicalPath();
            String d = df.getCanonicalPath();
            return d.equals(p) || d.startsWith(p + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public String getDocumentType(String documentId) throws FileNotFoundException {
        log("type " + documentId, null);
        return mimeOf(fileFor(documentId));
    }
}
