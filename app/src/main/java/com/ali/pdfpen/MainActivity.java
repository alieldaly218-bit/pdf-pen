package com.ali.pdfpen;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;

public class MainActivity extends Activity {
    private PageView page;
    private Button mode;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        final TextView number = new TextView(this);
        page = new PageView(this, number);
        button(bar, "فتح", v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("application/pdf");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 1);
        });
        mode = button(bar, "وضع: تقليب", v -> {
            page.pen = !page.pen;
            mode.setText(page.pen ? "وضع: قلم" : "وضع: تقليب");
        });
        button(bar, "تراجع", v -> page.undo());
        bar.addView(number);
        root.addView(bar);
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        if (getIntent().getData() != null) open(getIntent().getData());
    }

    private Button button(LinearLayout bar, String text, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        bar.addView(b);
        return b;
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res == RESULT_OK && data != null) open(data.getData());
    }

    private void open(Uri uri) {
        try {
            // اسم الملف + حجمه = مفتاح حفظ الرسم
            String key = uri.getLastPathSegment();
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                if (c.moveToFirst()) {
                    int n = c.getColumnIndex("_display_name"), s = c.getColumnIndex("_size");
                    if (n >= 0) key = c.getString(n) + "_" + (s >= 0 ? c.getLong(s) : 0);
                }
                c.close();
            }
            page.open(getContentResolver().openFileDescriptor(uri, "r"), key);
        } catch (Exception e) {
            Toast.makeText(this, "مش قادر أفتح الملف", Toast.LENGTH_LONG).show();
        }
    }
}
