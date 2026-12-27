package com.chroma98.camera.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.chroma98.camera.model.FilmStock;

import java.util.ArrayList;
import java.util.List;

/**
 * Horizontally scrollable retro film-canister / CCD badge selector strip.
 */
public final class FilmStripView extends HorizontalScrollView {

    public interface OnStockSelectedListener {
        void onStockSelected(FilmStock stock);
    }

    private final LinearLayout container;
    private final List<View> cards = new ArrayList<>();
    private final OnStockSelectedListener listener;
    private String selectedId = FilmStock.ALL[0].id;

    public FilmStripView(Context context, OnStockSelectedListener listener) {
        super(context);
        this.listener = listener;
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);

        container = new LinearLayout(context);
        container.setOrientation(LinearLayout.HORIZONTAL);
        container.setPadding(dp(12), dp(6), dp(12), dp(6));
        addView(container, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        buildCards();
    }

    private void buildCards() {
        container.removeAllViews();
        cards.clear();
        Context ctx = getContext();
        Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);

        for (FilmStock stock : FilmStock.ALL) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setTag(stock.id);
            card.setPadding(dp(10), dp(6), dp(10), dp(6));

            // Top emulsion stripe bar
            View stripe = new View(ctx);
            GradientDrawable stripeBg = new GradientDrawable();
            stripeBg.setColor(stock.badgeColor);
            stripeBg.setCornerRadius(dp(2));
            stripe.setBackground(stripeBg);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(42), dp(4));
            sp.bottomMargin = dp(5);
            card.addView(stripe, sp);

            // Short stock name
            TextView name = new TextView(ctx);
            name.setText(stock.shortName);
            name.setTypeface(mono);
            name.setTextSize(10.5f);
            name.setLetterSpacing(0.05f);
            name.setTextColor(0xFFF2F1EC);
            name.setGravity(Gravity.CENTER);
            card.addView(name);

            // Family / ISO tag
            TextView meta = new TextView(ctx);
            String tag = stock.family == FilmStock.Family.CCD_2000S
                    ? "CCD • " + stock.era.substring(2)
                    : (stock.monochrome ? "B&W • " + stock.isoTag : "ISO " + stock.isoTag);
            meta.setText(tag);
            meta.setTypeface(mono);
            meta.setTextSize(8.5f);
            meta.setTextColor(stock.family == FilmStock.Family.CCD_2000S ? 0xFF45C4D6 : 0xFF9B9A94);
            meta.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            mp.topMargin = dp(2);
            card.addView(meta, mp);

            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(84), dp(54));
            cp.rightMargin = dp(7);
            card.setLayoutParams(cp);

            card.setOnClickListener(v -> {
                selectedId = stock.id;
                updateSelectionStyles();
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (listener != null) listener.onStockSelected(stock);
            });

            cards.add(card);
            container.addView(card);
        }
        updateSelectionStyles();
    }

    public void selectStock(String stockId) {
        this.selectedId = stockId;
        updateSelectionStyles();
    }

    private void updateSelectionStyles() {
        for (int i = 0; i < cards.size(); i++) {
            View card = cards.get(i);
            FilmStock stock = FilmStock.ALL[i];
            boolean selected = stock.id.equals(selectedId);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(9));
            if (selected) {
                bg.setColor(0xFF212026);
                bg.setStroke(dp(1.6f), stock.badgeColor);
            } else {
                bg.setColor(0xFF141418);
                bg.setStroke(dp(1f), 0xFF2A2A32);
            }
            card.setBackground(bg);
            card.setAlpha(selected ? 1f : 0.78f);
        }
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
