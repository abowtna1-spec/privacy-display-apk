package com.privacydisplay.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * High-efficiency custom View rendering privacy screen filters with zero allocation in onDraw().
 * Supports 5 modes: Vignette, Sharp Side Curtains, Keyboard Shield, Micro-Louvers, and Full Dim.
 */
public class PrivacyOverlayView extends View {

    private final Paint leftPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint topPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bottomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fullPaint = new Paint();
    private final Paint louverPaint = new Paint();

    private int mode = Prefs.MODE_VIGNETTE;
    private int darkness = 70;      // 15..100
    private int sideWidthPct = 28;  // 10..48
    private int softness = 55;      // 0..100
    private int keyboardPct = 38;   // 20..55
    private int baseColor = Color.BLACK;
    private float tiltBoost = 0f;   // 0..1 extra darkness/narrowing from device tilt

    private float leftEdgeX = 0f;
    private float rightEdgeX = 0f;
    private float topEdgeY = 0f;
    private float kbTopY = 0f;

    private int cachedLouverColor = -1;
    private boolean shadersDirty = true;

    public PrivacyOverlayView(Context context) {
        super(context);
        init();
    }

    public PrivacyOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public PrivacyOverlayView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void applyPrefs(Prefs prefs) {
        this.mode = prefs.getMode();
        this.darkness = prefs.getDarkness();
        this.sideWidthPct = prefs.getSideWidth();
        this.softness = prefs.getSoftness();
        this.keyboardPct = prefs.getKeyboardPct();
        this.baseColor = prefs.getTintBaseColor();
        this.shadersDirty = true;
        invalidate();
    }

    public void setTiltBoost(float boost) {
        float clamped = Math.max(0f, Math.min(1f, boost));
        if (Math.abs(clamped - this.tiltBoost) > 0.02f) {
            this.tiltBoost = clamped;
            this.shadersDirty = true;
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        shadersDirty = true;
    }

    private int argb(int alpha, int rgbColor) {
        int a = Math.max(0, Math.min(255, alpha));
        return Color.argb(a, Color.red(rgbColor), Color.green(rgbColor), Color.blue(rgbColor));
    }

    private void ensureLouverShader() {
        if (cachedLouverColor == baseColor && louverPaint.getShader() != null) {
            return;
        }
        cachedLouverColor = baseColor;
        // Tiny 6x6 micro-louver tile mimicking vertical polarizing lines on a privacy film
        Bitmap tile = Bitmap.createBitmap(6, 6, Bitmap.Config.ARGB_8888);
        Canvas tc = new Canvas(tile);
        Paint p = new Paint();
        // Alternating opaque-dark / clear vertical bars + faint horizontal dot-grid
        p.setColor(argb(215, baseColor));
        tc.drawRect(0, 0, 2, 6, p);
        p.setColor(argb(90, baseColor));
        tc.drawRect(2, 0, 3, 6, p);
        tc.drawRect(5, 0, 6, 6, p);
        p.setColor(argb(65, baseColor));
        tc.drawRect(0, 3, 6, 4, p);
        louverPaint.setShader(new BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
    }

    private void rebuildShaders(int w, int h) {
        if (w <= 0 || h <= 0) return;

        float effDark = Math.min(1f, (darkness / 100f) + tiltBoost * 0.28f);
        int edgeAlpha = Math.round(effDark * 250f);
        float effWidthPct = Math.min(48f, sideWidthPct + tiltBoost * 10f) / 100f;
        float softF = softness / 100f;

        float sideSpan = w * effWidthPct;
        leftEdgeX = sideSpan;
        rightEdgeX = w - sideSpan;

        if (mode == Prefs.MODE_CURTAIN) {
            // Sharp vertical side curtains with compact transition band
            float solidStop = Math.max(0.18f, 0.88f - softF * 0.55f);
            int[] leftColors = new int[]{
                    argb(edgeAlpha, baseColor),
                    argb(edgeAlpha, baseColor),
                    argb(Math.round(edgeAlpha * 0.45f), baseColor),
                    argb(0, baseColor)
            };
            float[] leftStops = new float[]{0f, solidStop, Math.min(0.98f, solidStop + 0.09f), 1f};
            leftPaint.setShader(new LinearGradient(0, 0, leftEdgeX, 0, leftColors, leftStops, Shader.TileMode.CLAMP));

            int[] rightColors = new int[]{
                    argb(0, baseColor),
                    argb(Math.round(edgeAlpha * 0.45f), baseColor),
                    argb(edgeAlpha, baseColor),
                    argb(edgeAlpha, baseColor)
            };
            float[] rightStops = new float[]{0f, Math.max(0.02f, 1f - solidStop - 0.09f), 1f - solidStop, 1f};
            rightPaint.setShader(new LinearGradient(rightEdgeX, 0, w, 0, rightColors, rightStops, Shader.TileMode.CLAMP));
        } else {
            // Smooth Samsung-style OLED side darkening curve
            float midStop = 0.25f + (1f - softF) * 0.40f;
            int midAlpha = Math.round(edgeAlpha * (0.42f + (1f - softF) * 0.30f));
            int[] leftColors = new int[]{
                    argb(edgeAlpha, baseColor),
                    argb(midAlpha, baseColor),
                    argb(0, baseColor)
            };
            float[] leftStops = new float[]{0f, midStop, 1f};
            leftPaint.setShader(new LinearGradient(0, 0, leftEdgeX, 0, leftColors, leftStops, Shader.TileMode.CLAMP));

            int[] rightColors = new int[]{
                    argb(0, baseColor),
                    argb(midAlpha, baseColor),
                    argb(edgeAlpha, baseColor)
            };
            float[] rightStops = new float[]{0f, 1f - midStop, 1f};
            rightPaint.setShader(new LinearGradient(rightEdgeX, 0, w, 0, rightColors, rightStops, Shader.TileMode.CLAMP));
        }

        // Subtle top vignette
        topEdgeY = h * 0.14f;
        int topAlpha = Math.round(edgeAlpha * 0.42f);
        topPaint.setShader(new LinearGradient(
                0, 0, 0, topEdgeY,
                argb(topAlpha, baseColor),
                argb(0, baseColor),
                Shader.TileMode.CLAMP
        ));

        // Keyboard / bottom shield
        if (mode == Prefs.MODE_KEYBOARD) {
            kbTopY = h * (1f - (keyboardPct / 100f));
            int kbAlpha = Math.round(Math.min(1f, effDark * 0.92f) * 235f);
            bottomPaint.setShader(new LinearGradient(
                    0, kbTopY, 0, h,
                    new int[]{
                            argb(0, baseColor),
                            argb(Math.round(kbAlpha * 0.65f), baseColor),
                            argb(kbAlpha, baseColor)
                    },
                    new float[]{0f, 0.25f, 1f},
                    Shader.TileMode.CLAMP
            ));
        } else {
            kbTopY = h * 0.88f;
            int botAlpha = Math.round(edgeAlpha * 0.35f);
            bottomPaint.setShader(new LinearGradient(
                    0, kbTopY, 0, h,
                    argb(0, baseColor),
                    argb(botAlpha, baseColor),
                    Shader.TileMode.CLAMP
            ));
        }

        // Full dim veil
        if (mode == Prefs.MODE_FULL) {
            int fullAlpha = Math.round(Math.min(1f, effDark * 0.82f) * 240f);
            fullPaint.setColor(argb(fullAlpha, baseColor));
        } else {
            // Very slight center dimming on extreme tilt boost only
            int centerTilt = Math.round(tiltBoost * 75f);
            fullPaint.setColor(argb(centerTilt, baseColor));
        }

        // Louvers shader
        if (mode == Prefs.MODE_LOUVERS) {
            ensureLouverShader();
            int louverAlpha = Math.round(Math.min(1f, effDark * 0.72f + 0.12f) * 210f);
            louverPaint.setAlpha(louverAlpha);
        }

        shadersDirty = false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (shadersDirty) {
            rebuildShaders(w, h);
        }

        if (mode == Prefs.MODE_LOUVERS) {
            canvas.drawRect(0, 0, w, h, louverPaint);
        }

        if (Color.alpha(fullPaint.getColor()) > 0) {
            canvas.drawRect(0, 0, w, h, fullPaint);
        }

        canvas.drawRect(0, 0, leftEdgeX, h, leftPaint);
        canvas.drawRect(rightEdgeX, 0, w, h, rightPaint);
        canvas.drawRect(0, 0, w, topEdgeY, topPaint);
        canvas.drawRect(0, kbTopY, w, h, bottomPaint);
    }
}
