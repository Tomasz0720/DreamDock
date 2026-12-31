package com.dreamdock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import com.dreamdock.core.ControllerPacket;
import com.dreamdock.core.M;
import com.dreamdock.core.Pointer;

/** Live check of the controller: where it points, the touchpad and each button. */
final class ControllerTestView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    final Pointer pointer = new Pointer();
    private ControllerPacket packet;
    private long last;

    ControllerTestView(Context c) { super(c); dp = getResources().getDisplayMetrics().density; }

    void show(ControllerPacket p) {
        long now = System.nanoTime();
        pointer.update(p, last == 0 ? .016f : Math.min(.1f, (now - last) / 1e9f));
        last = now;
        packet = p;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), (int) (150 * dp)); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), field = w - 128 * dp;
        paint.setColor(0x26000000);
        c.drawRoundRect(0, 0, field, h, 20*dp, 20*dp, paint);
        paint.setColor(0x24FFFFFF);
        c.drawRect(field/2 - dp/2, 14*dp, field/2 + dp/2, h - 14*dp, paint);
        c.drawRect(14*dp, h/2 - dp/2, field - 14*dp, h/2 + dp/2, paint);
        float px = w - 58*dp;
        boolean on = packet != null;
        paint.setColor(0x26000000);
        c.drawRoundRect(px - 30*dp, 0, px + 30*dp, h, 30*dp, 30*dp, paint);
        button(c, px, 34*dp, 23*dp, ControllerPacket.CLICK);
        button(c, px, 82*dp, 9*dp, ControllerPacket.APP);
        button(c, px, 112*dp, 9*dp, ControllerPacket.HOME);
        button(c, px + 42*dp, 72*dp, 6*dp, ControllerPacket.VOL_UP);
        button(c, px + 42*dp, 94*dp, 6*dp, ControllerPacket.VOL_DOWN);
        if (!on) return;
        paint.setColor(0xFFFFFFFF);
        if (packet.touching) c.drawCircle(px + (packet.touchX - .5f) * 36*dp, 34*dp + (packet.touchY - .5f) * 36*dp, 4*dp, paint);
        float[] d = M.rotate(pointer.rotation, 0, 0, -1);
        float yaw = (float) Math.atan2(d[0], -d[2]), pitch = (float) Math.asin(M.clamp(d[1], -1, 1));
        paint.setColor(0xFF7CC0FF);
        c.drawCircle(M.clamp(field/2 + yaw / .9f * field/2, 8*dp, field - 8*dp), M.clamp(h/2 - pitch / .7f * h/2, 8*dp, h - 8*dp), 8*dp, paint);
    }

    private void button(Canvas c, float x, float y, float r, int which) {
        paint.setColor(packet != null && packet.down(which) ? 0xFF7CC0FF : 0x38FFFFFF);
        c.drawCircle(x, y, r, paint);
    }
}
