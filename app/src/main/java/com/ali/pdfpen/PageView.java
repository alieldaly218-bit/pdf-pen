package com.ali.pdfpen;

import android.content.Context;
import android.graphics.*;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.view.*;
import android.widget.TextView;
import android.widget.Toast;
import com.shockwave.pdfium.PdfDocument;
import com.shockwave.pdfium.PdfiumCore;
import com.shockwave.pdfium.util.Size;
import java.io.*;
import java.util.ArrayList;

public class PageView extends View {
    boolean pen;
    private final PdfiumCore core;
    private final TextView number;
    private PdfDocument doc;
    private Bitmap bmp;
    private String key;
    private int index;
    // كل خط: نقاط x,y منسوبة لعرض الصفحة
    private ArrayList<ArrayList<Float>> strokes = new ArrayList<>();
    private ArrayList<Float> current;
    private final Matrix m = new Matrix();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final ScaleGestureDetector zoom;
    private float lastX, lastY, downX, zoomed = 1;
    private boolean multi;

    PageView(Context c, TextView number) {
        super(c);
        this.number = number;
        core = new PdfiumCore(c);
        ink.setColor(Color.BLUE);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        zoom = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                float next = Math.max(1, Math.min(4, zoomed * d.getScaleFactor()));
                m.postScale(next / zoomed, next / zoomed, d.getFocusX(), d.getFocusY());
                zoomed = next;
                invalidate();
                return true;
            }
        });
    }

    void open(ParcelFileDescriptor fd, String k) throws IOException {
        PdfDocument next = core.newDocument(fd);
        if (doc != null) core.closeDocument(doc);
        doc = next;
        key = k.replaceAll("[\\\\/:*?\"<>|]", "_");
        index = 0;
        post(this::load);
    }

    private void load() {
        if (doc == null || getWidth() == 0) return;
        core.openPage(doc, index);
        Size s = core.getPageSize(doc, index);
        float ratio = (float) s.getHeight() / s.getWidth();
        int w = (int) (getWidth() * 1.5f), h = (int) (w * ratio);
        if (h > 2000) { h = 2000; w = (int) (h / ratio); }
        if (bmp != null) bmp.recycle();
        bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        bmp.eraseColor(Color.WHITE);
        core.renderPageBitmap(doc, bmp, index, 0, 0, w, h, true);
        read();
        fit();
        number.setText((index + 1) + " / " + core.getPageCount(doc));
    }

    private void fit() {
        if (bmp == null) return;
        float s = Math.min((float) getWidth() / bmp.getWidth(), (float) getHeight() / bmp.getHeight());
        m.reset();
        m.postScale(s, s);
        m.postTranslate((getWidth() - bmp.getWidth() * s) / 2, (getHeight() - bmp.getHeight() * s) / 2);
        zoomed = 1;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { post(this::load); }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Color.GRAY);
        if (bmp == null) return;
        c.concat(m);
        c.drawBitmap(bmp, 0, 0, smooth);
        float w = bmp.getWidth();
        ink.setStrokeWidth(w * 0.004f);
        for (ArrayList<Float> s : strokes) {
            Path p = new Path();
            p.moveTo(s.get(0) * w, s.get(1) * w);
            for (int i = 0; i < s.size(); i += 2) p.lineTo(s.get(i) * w, s.get(i + 1) * w);
            c.drawPath(p, ink);
        }
    }

    private void add(float x, float y) {
        Matrix inv = new Matrix();
        m.invert(inv);
        float[] p = {x, y};
        inv.mapPoints(p);
        current.add(p[0] / bmp.getWidth());
        current.add(p[1] / bmp.getWidth());
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (bmp == null) return true;
        zoom.onTouchEvent(e);
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                multi = false;
                downX = lastX = x;
                lastY = y;
                if (pen) {
                    current = new ArrayList<>();
                    add(x, y);
                    strokes.add(current);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                multi = true;
                if (current != null) strokes.remove(strokes.size() - 1);
                current = null;
                break;
            case MotionEvent.ACTION_MOVE:
                if (current != null) add(x, y);
                else if (!multi && !pen && zoomed > 1) m.postTranslate(x - lastX, y - lastY);
                lastX = x;
                lastY = y;
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (current != null) {
                    current = null;
                    save();
                } else if (!multi && !pen && zoomed == 1 && Math.abs(x - downX) > getWidth() / 5) {
                    // كتاب عربي أو إنجليزي: السحب لليسار = الصفحة التالية
                    int n = index + (x < downX ? 1 : -1);
                    if (n >= 0 && n < core.getPageCount(doc)) { index = n; load(); }
                }
                break;
        }
        invalidate();
        return true;
    }

    void undo() {
        if (strokes.isEmpty()) return;
        strokes.remove(strokes.size() - 1);
        save();
        invalidate();
    }

    private File file() {
        File dir = new File(Environment.getExternalStorageDirectory(), "PdfPen/" + key);
        dir.mkdirs();
        return new File(dir, index + ".ink");
    }

    private void save() {
        try (ObjectOutputStream o = new ObjectOutputStream(new FileOutputStream(file()))) {
            o.writeObject(strokes);
        } catch (IOException ex) {
            Toast.makeText(getContext(), "الرسم ما اتحفظش!", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("unchecked")
    private void read() {
        strokes = new ArrayList<>();
        File f = file();
        if (!f.exists()) return;
        try (ObjectInputStream in = new ObjectInputStream(new FileInputStream(f))) {
            strokes = (ArrayList<ArrayList<Float>>) in.readObject();
        } catch (Exception ex) {
            Toast.makeText(getContext(), "مش قادر أقرأ الرسم", Toast.LENGTH_LONG).show();
        }
    }
}
