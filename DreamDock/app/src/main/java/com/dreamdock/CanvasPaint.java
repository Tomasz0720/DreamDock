package com.dreamdock;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.text.TextPaint;
import android.text.TextUtils;
import com.dreamdock.core.Paint2D;

final class CanvasPaint implements Paint2D {
    private static final Typeface BOLD = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Bitmap bitmap;
    private final Canvas canvas;
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    CanvasPaint(int w, int h) { bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); canvas = new Canvas(bitmap); }

    /** Wraps a finished picture, only for uploading. */
    CanvasPaint(Bitmap ready) { bitmap = ready; canvas = null; }

    @Override public void clear() { canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR); }

    @Override public void round(float x, float y, float w, float h, float r, int c) {
        paint.setColor(c);
        canvas.drawRoundRect(x, y, x + w, y + h, r, r, paint);
    }

    @Override public void grad(float x, float y, float w, float h, float r, int top, int bottom) {
        paint.setColor(Color.WHITE);
        paint.setShader(new LinearGradient(0, y, 0, y + h, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(x, y, x + w, y + h, r, r, paint);
        paint.setShader(null);
    }

    @Override public void ring(float x, float y, float r, float width, int c) {
        paint.setColor(c);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        canvas.drawCircle(x, y, r, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public void line(float width, int c, float... p) {
        paint.setColor(c);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(path(p), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static Path path(float[] p) {
        Path path = new Path();
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        return path;
    }

    @Override public void circle(float x, float y, float r, int c) { paint.setColor(c); canvas.drawCircle(x, y, r, paint); }

    @Override public void poly(int c, float... p) {
        Path path = path(p);
        path.close();
        paint.setColor(c);
        canvas.drawPath(path, paint);
    }

    @Override public void text(String s, float x, float y, float size, int c, boolean bold, int align, float maxW) {
        paint.setColor(c);
        paint.setTextSize(size);
        paint.setTypeface(bold ? BOLD : Typeface.SANS_SERIF);
        String t = TextUtils.ellipsize(s, paint, maxW, TextUtils.TruncateAt.END).toString();
        float w = paint.measureText(t);
        canvas.drawText(t, align == LEFT ? x : align == CENTER ? x - w / 2 : x - w, y, paint);
    }

    @Override public float measure(String s, float size, boolean bold) {
        paint.setTextSize(size);
        paint.setTypeface(bold ? BOLD : Typeface.SANS_SERIF);
        return paint.measureText(s);
    }

    @Override public void image(Object o, float x, float y, float w, float h, float r) {
        Bitmap b = (Bitmap) o;
        float k = Math.max(w / b.getWidth(), h / b.getHeight());
        Matrix m = new Matrix();
        m.setScale(k, k);
        m.postTranslate(x + (w - b.getWidth() * k) / 2, y + (h - b.getHeight() * k) / 2);
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setLocalMatrix(m);
        paint.setColor(Color.WHITE);
        paint.setShader(s);
        canvas.drawRoundRect(x, y, x + w, y + h, r, r, paint);
        paint.setShader(null);
    }

    @Override public void upload() { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0); }
}
