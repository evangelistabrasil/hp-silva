package com.evangelistapsilva.hpsilva;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Janelinha flutuante por cima de todos os apps (permissão "Sobrepor a outros apps"). */
public final class Mini {
    private static Mini inst;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final GradientDrawable bgShape = new GradientDrawable();
    private final LinearLayout root;
    private final TextView time;
    private final FrameLayout bar;
    private final View fill;
    private final LinearLayout row;
    private final TextView pp;
    private final WindowManager.LayoutParams lp;
    private boolean compact;
    private long flashUntil = 0;

    @SuppressWarnings("deprecation")
    @SuppressLint("ClickableViewAccessibility")
    private Mini(Context c) {
        ctx = c;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        SharedPreferences sp = c.getSharedPreferences("mini", Context.MODE_PRIVATE);
        compact = sp.getBoolean("compact", false);

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(6), dp(12), dp(10));
        bgShape.setCornerRadius(dp(16));
        root.setBackground(bgShape);
        root.setElevation(dp(8));

        time = new TextView(c);
        time.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        time.setFontFeatureSettings("tnum");
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        time.setGravity(Gravity.CENTER);
        time.setIncludeFontPadding(false);
        time.setLetterSpacing(-0.02f);
        root.addView(time, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        bar = new FrameLayout(c);
        fill = new View(c);
        bar.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        barLp.topMargin = dp(4);
        root.addView(bar, barLp);

        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(8);
        root.addView(row, rowLp);

        button("−1", () -> Timer.adjust(ctx, -60));
        pp = button("Iniciar", () -> Timer.toggle(ctx));
        button("+1", () -> Timer.adjust(ctx, 60));
        button("Abrir", this::openApp);
        button("✕", () -> {
            hide();
            MainActivity.pushState();
        });

        int tipo = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT, tipo,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = sp.getInt("x", dp(16));
        lp.y = sp.getInt("y", dp(120));

        // Arrastar pelos números; toque longo liga/desliga o modo compacto.
        time.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy;
            int ox, oy;
            boolean moved;
            long down;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX();
                        sy = e.getRawY();
                        ox = lp.x;
                        oy = lp.y;
                        moved = false;
                        down = System.currentTimeMillis();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved = true;
                        if (moved) {
                            lp.x = ox + (int) dx;
                            lp.y = oy + (int) dy;
                            wm.updateViewLayout(root, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) {
                            sp.edit().putInt("x", lp.x).putInt("y", lp.y).apply();
                        } else if (System.currentTimeMillis() - down > 450) {
                            compact = !compact;
                            sp.edit().putBoolean("compact", compact).apply();
                            applyCompact();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });

        applyCompact();
        wm.addView(root, lp);
        tick();
    }

    public static void show(Context c) {
        if (inst == null) inst = new Mini(c.getApplicationContext());
    }

    public static void hide() {
        if (inst == null) return;
        Mini m = inst;
        inst = null;
        m.h.removeCallbacksAndMessages(null);
        try {
            m.wm.removeView(m.root);
        } catch (Exception ignored) {
        }
    }

    public static boolean isShowing() {
        return inst != null;
    }

    public static void flash() {
        if (inst != null) inst.flashUntil = System.currentTimeMillis() + 4000;
    }

    private void openApp() {
        Intent i = new Intent(ctx, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        ctx.startActivity(i);
        hide();
    }

    private TextView button(String texto, Runnable acao) {
        TextView b = new TextView(ctx);
        b.setText(texto);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        b.setMinWidth(dp(36));
        b.setMinHeight(dp(34));
        GradientDrawable fundo = new GradientDrawable();
        fundo.setCornerRadius(dp(8));
        b.setBackground(fundo);
        b.setOnClickListener(v -> {
            acao.run();
            MainActivity.pushState();
            if (inst != null) tickNow();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = dp(3);
        p.rightMargin = dp(3);
        row.addView(b, p);
        return b;
    }

    private void applyCompact() {
        row.setVisibility(compact ? View.GONE : View.VISIBLE);
        lp.width = dp(compact ? 190 : 260);
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 32 : 40);
        if (root.getParent() != null) wm.updateViewLayout(root, lp);
    }

    private void tickNow() {
        h.removeCallbacksAndMessages(null);
        tick();
    }

    private void tick() {
        Timer.check(ctx);
        long agora = System.currentTimeMillis();
        boolean done = "done".equals(Timer.state);
        long seg;
        boolean negativo = false;
        if (done) {
            seg = Timer.over ? Math.max(0, (agora - Timer.endAt) / 1000) : 0;
            negativo = Timer.over && seg > 0;
        } else {
            seg = Math.max(0, (Timer.rem() + 999) / 1000);
        }
        time.setText((negativo ? "−" : "") + pad(seg / 3600) + ":" + pad((seg % 3600) / 60) + ":" + pad(seg % 60));

        boolean piscando = done && agora < flashUntil && (agora / 450) % 2 == 0;
        int fundo = piscando ? Timer.ac : Timer.bg;
        int texto = piscando ? Timer.bg : Timer.fg;
        bgShape.setColor(fundo);
        bgShape.setStroke(dp(1), (texto & 0xFFFFFF) | 0x33000000);
        time.setTextColor(negativo ? Timer.ac : texto);

        float frac = (!done && Timer.total > 0) ? Math.max(0f, Math.min(1f, (float) Timer.rem() / Timer.total)) : 0f;
        bar.setBackgroundColor((Timer.fg & 0xFFFFFF) | 0x26000000);
        fill.setBackgroundColor(Timer.ac);
        ViewGroup.LayoutParams fp = fill.getLayoutParams();
        int w = (int) (frac * bar.getWidth());
        if (fp.width != w) {
            fp.width = w;
            fill.setLayoutParams(fp);
        }

        String rotulo;
        if ("running".equals(Timer.state)) rotulo = "Pausar";
        else if ("paused".equals(Timer.state)) rotulo = "Continuar";
        else rotulo = done ? "Parar" : "Iniciar";
        pp.setText(rotulo);

        for (int i = 0; i < row.getChildCount(); i++) {
            TextView b = (TextView) row.getChildAt(i);
            boolean principal = b == pp;
            ((GradientDrawable) b.getBackground()).setColor(principal ? Timer.ac : (Timer.fg & 0xFFFFFF) | 0x24000000);
            b.setTextColor(principal ? Timer.bg : Timer.fg);
        }
        h.postDelayed(() -> {
            if (inst == this) tick();
        }, 200);
    }

    private static String pad(long n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
    }
}
