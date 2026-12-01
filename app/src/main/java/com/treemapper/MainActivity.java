package com.treemapper;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    static final int REQ_DIR = 1, REQ_SAVE = 2;
    static final int PREVIEW_CHARS = 30000;
    static final long MAX_TOTAL_CHARS = 8000000L;
    static final Set<String> SKIP = new HashSet<>(Arrays.asList(
            ".git", "node_modules", "build", ".gradle", "__pycache__", ".idea", ".cxx", "dist"));
    static final Set<String> TEXT = new HashSet<>(Arrays.asList(
            "java", "kt", "kts", "c", "h", "cpp", "hpp", "cc", "cs", "py", "js", "ts", "xml", "json",
            "md", "txt", "sh", "bat", "gradle", "yml", "yaml", "html", "css", "cfg", "ini",
            "properties", "cmake", "rs", "go", "toml", "mk", "s", "sql", "csv"));

    Uri treeUri;
    TextView status, out;
    CheckBox cbSize, cbSkip, cbContent;
    EditText etDepth, etKb;
    Button btnRun, btnCopy, btnSave;
    String result = "";
    int dirCount, fileCount;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        Button pick = new Button(this);
        pick.setText("اختيار مجلد");
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, REQ_DIR);
        });
        root.addView(pick);

        status = new TextView(this);
        status.setText("لم يتم اختيار مجلد بعد");
        root.addView(status);

        cbSize = check("إظهار حجم الملفات", true, root);
        cbSkip = check("تخطي المجلدات الثقيلة (.git, node_modules, build)", true, root);
        cbContent = check("تضمين محتوى الملفات النصية", false, root);

        etDepth = field("أقصى عمق للشجرة", "10", root);
        etKb = field("أقصى حجم للملف المضمّن (كيلوبايت)", "200", root);

        btnRun = new Button(this);
        btnRun.setText("إنشاء الشجرة");
        btnRun.setEnabled(false);
        btnRun.setOnClickListener(v -> run());
        root.addView(btnRun);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        btnCopy = new Button(this);
        btnCopy.setText("نسخ");
        btnCopy.setEnabled(false);
        btnCopy.setOnClickListener(v -> copy());
        btnSave = new Button(this);
        btnSave.setText("حفظ كملف txt");
        btnSave.setEnabled(false);
        btnSave.setOnClickListener(v -> save());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(btnCopy, lp);
        row.addView(btnSave, lp);
        root.addView(row);

        ScrollView sv = new ScrollView(this);
        out = new TextView(this);
        out.setTextIsSelectable(true);
        out.setTypeface(android.graphics.Typeface.MONOSPACE);
        out.setTextSize(12);
        out.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        sv.addView(out);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    CheckBox check(String t, boolean on, LinearLayout p) {
        CheckBox c = new CheckBox(this);
        c.setText(t);
        c.setChecked(on);
        p.addView(c);
        return c;
    }

    EditText field(String hint, String val, LinearLayout p) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(val);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        p.addView(e);
        return e;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_DIR) {
            treeUri = data.getData();
            status.setText("المجلد: " + DocumentsContract.getTreeDocumentId(treeUri));
            btnRun.setEnabled(true);
        } else if (req == REQ_SAVE) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(result.getBytes("UTF-8"));
                toast("تم الحفظ");
            } catch (Exception e) {
                toast("فشل الحفظ: " + e.getMessage());
            }
        }
    }

    void run() {
        final boolean size = cbSize.isChecked(), skip = cbSkip.isChecked(), content = cbContent.isChecked();
        final int depth = num(etDepth, 10), maxKb = num(etKb, 200);
        btnRun.setEnabled(false);
        status.setText("جارٍ العمل...");
        new Thread(() -> {
            dirCount = 0;
            fileCount = 0;
            StringBuilder sb = new StringBuilder();
            List<String[]> files = new ArrayList<>();
            String rootId = DocumentsContract.getTreeDocumentId(treeUri);
            String rootName = rootId.substring(rootId.lastIndexOf(':') + 1);
            if (rootName.isEmpty()) rootName = "root";
            sb.append(rootName).append("/ (dir)\n");
            walk(rootId, "", 1, depth, sb, "  ", files, size, skip);
            StringBuilder full = new StringBuilder();
            full.append("# Tree: ").append(rootName).append("  (dirs: ").append(dirCount)
                    .append(", files: ").append(fileCount).append(")\n\n").append(sb);
            if (content) {
                full.append("\n\n# ===== FILE CONTENTS =====\n");
                for (String[] f : files) {
                    if (full.length() > MAX_TOTAL_CHARS) {
                        full.append("\n[stopped: output size limit reached]\n");
                        break;
                    }
                    long sz = Long.parseLong(f[3]);
                    if (!TEXT.contains(f[2]) || sz > maxKb * 1024L) continue;
                    String txt = readText(f[0]);
                    if (txt == null) continue;
                    full.append("\n===== ").append(f[1]).append(" =====\n").append(txt).append("\n");
                }
            }
            result = full.toString();
            final String preview = result.length() > PREVIEW_CHARS
                    ? result.substring(0, PREVIEW_CHARS) + "\n\n... (preview only, save the file to get everything)"
                    : result;
            runOnUiThread(() -> {
                out.setText(preview);
                status.setText("تم: " + dirCount + " مجلد، " + fileCount + " ملف، حجم النص "
                        + fmt(result.length()) + "، تقدير التوكنز ~" + (result.length() / 4));
                btnRun.setEnabled(true);
                btnCopy.setEnabled(true);
                btnSave.setEnabled(true);
            });
        }).start();
    }

    void walk(String docId, String path, int depth, int max, StringBuilder sb, String indent,
              List<String[]> files, boolean size, boolean skip) {
        if (depth > max) return;
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId);
        List<String[]> items = new ArrayList<>();
        Cursor c = null;
        try {
            c = getContentResolver().query(kids, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE}, null, null, null);
            if (c == null) return;
            while (c.moveToNext()) {
                items.add(new String[]{c.getString(0), c.getString(1), c.getString(2),
                        c.isNull(3) ? "0" : String.valueOf(c.getLong(3))});
            }
        } catch (Exception e) {
            sb.append(indent).append("[read error]\n");
            return;
        } finally {
            if (c != null) c.close();
        }
        Collections.sort(items, (a, b) -> {
            boolean da = isDir(a[2]), db = isDir(b[2]);
            if (da != db) return da ? -1 : 1;
            return a[1].compareToIgnoreCase(b[1]);
        });
        for (String[] it : items) {
            String name = it[1];
            if (isDir(it[2])) {
                dirCount++;
                if (skip && SKIP.contains(name)) {
                    sb.append(indent).append(name).append("/ (dir, skipped)\n");
                    continue;
                }
                sb.append(indent).append(name).append("/ (dir)\n");
                walk(it[0], path + name + "/", depth + 1, max, sb, indent + "  ", files, size, skip);
            } else {
                fileCount++;
                int dot = name.lastIndexOf('.');
                String ext = dot >= 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "none";
                sb.append(indent).append(name).append(" (file, ").append(ext);
                if (size) sb.append(", ").append(fmt(Long.parseLong(it[3])));
                sb.append(")\n");
                files.add(new String[]{it[0], path + name, ext, it[3]});
            }
        }
    }

    String readText(String docId) {
        try (InputStream is = getContentResolver().openInputStream(
                DocumentsContract.buildDocumentUriUsingTree(treeUri, docId))) {
            if (is == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    void copy() {
        if (result.length() > 400000) {
            toast("النص كبير جدا للنسخ، استخدم حفظ كملف");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("tree", result));
        toast("تم النسخ");
    }

    void save() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE, "tree.txt");
        startActivityForResult(i, REQ_SAVE);
    }

    static boolean isDir(String mime) {
        return DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
    }

    static int num(EditText e, int def) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (Exception x) {
            return def;
        }
    }

    static String fmt(long b) {
        if (b < 1024) return b + "B";
        if (b < 1024 * 1024) return (b / 1024) + "KB";
        return String.format(Locale.US, "%.1fMB", b / 1048576.0);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
