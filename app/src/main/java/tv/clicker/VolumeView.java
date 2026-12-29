package tv.clicker;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/** The upright volume bar at the right edge of the TV. Sizes are in dp. */
final class VolumeView extends View {
    static final int WIDTH = 60, HEIGHT = 264;
    private static final float TOP = 56, BOTTOM = 208, HALF = 7;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path(), speaker = new Path();
    private final Shader warm = new LinearGradient(0, TOP, 0, BOTTOM, Color.rgb(255, 158, 102), Color.rgb(255, 106, 56), Shader.TileMode.CLAMP);
    private final float d;
    private int level = -1;
    private float filled;
    private ValueAnimator moving;

    VolumeView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setColor(Color.rgb(242, 239, 233));
        icon.setStyle(Paint.Style.STROKE);
        icon.setStrokeWidth(1.8f);
        icon.setStrokeCap(Paint.Cap.ROUND);
        icon.setStrokeJoin(Paint.Join.ROUND);
        icon.setColor(Color.rgb(242, 239, 233));
        clip.addRoundRect(WIDTH / 2f - HALF, TOP, WIDTH / 2f + HALF, BOTTOM, HALF, HALF, Path.Direction.CW);
        float x = WIDTH / 2f - 12, y = 224; // the same speaker as on the phone page
        speaker.moveTo(x + 4, y + 9);
        speaker.lineTo(x + 4, y + 15);
        speaker.lineTo(x + 8, y + 15);
        speaker.lineTo(x + 13, y + 19);
        speaker.lineTo(x + 13, y + 5);
        speaker.lineTo(x + 8, y + 9);
        speaker.close();
    }

    void show(int now) {
        boolean first = level < 0;
        level = now;
        if (moving != null) moving.cancel();
        float to = (float) now / Volume.MAX;
        if (first) { filled = to; invalidate(); return; }
        moving = ValueAnimator.ofFloat(filled, to).setDuration(120);
        moving.addUpdateListener(a -> { filled = (float) a.getAnimatedValue(); invalidate(); });
        moving.start();
    }

    @Override protected void onDraw(Canvas c) {
        c.scale(d, d);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb(238, 23, 25, 31));
        c.drawRoundRect(0, 0, WIDTH, HEIGHT, 30, 30, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1);
        p.setColor(Color.argb(28, 255, 255, 255));
        c.drawRoundRect(.5f, .5f, WIDTH - .5f, HEIGHT - .5f, 29.5f, 29.5f, p);

        text.setTextSize(level == 0 ? 15 : 21);
        c.drawText(level == 0 ? "Mute" : String.valueOf(level), WIDTH / 2f, 38, text);

        c.save();
        c.clipPath(clip);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.argb(38, 255, 255, 255));
        c.drawRect(0, TOP, WIDTH, BOTTOM, p);
        if (filled > 0) {
            p.setColor(Color.WHITE);
            p.setShader(warm);
            c.drawRoundRect(WIDTH / 2f - HALF, BOTTOM - filled * (BOTTOM - TOP), WIDTH / 2f + HALF, BOTTOM + HALF, HALF, HALF, p);
        }
        c.restore();

        c.drawPath(speaker, icon);
        float x = WIDTH / 2f + 5, y = 236;
        if (level == 0) {
            c.drawLine(x, y - 3, x + 6, y + 3, icon);
            c.drawLine(x + 6, y - 3, x, y + 3, icon);
        } else {
            c.drawArc(x - 5, y - 4, x + 3, y + 4, -50, 100, false, icon);
            if (level > Volume.MAX / 2) c.drawArc(x - 8, y - 7.5f, x + 7, y + 7.5f, -50, 100, false, icon);
        }
    }
}
