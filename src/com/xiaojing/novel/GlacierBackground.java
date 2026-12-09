package com.xiaojing.novel;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** 蓝白幻想背景：#F4F8FF 底 + 冰蓝/淡紫柔光 */
public class GlacierBackground extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean init;

    public GlacierBackground(Context c) { super(c); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (!init) {
            p.setShader(new LinearGradient(0, 0, w, h,
                new int[]{0xFFF7FAFF, 0xFFEDF3FF, 0xFFF4F8FF}, null, Shader.TileMode.CLAMP));
            init = true;
        }
        c.drawRect(0, 0, w, h, p);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new RadialGradient(w * 0.82f, h * 0.10f, w * 0.85f,
            new int[]{0x55A9CBFF, 0x00000000}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, g);
        Paint g2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        g2.setShader(new RadialGradient(w * 0.12f, h * 0.78f, w * 0.75f,
            new int[]{0x336E7BFF, 0x00000000}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, g2);
    }
}
