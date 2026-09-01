package com.repotrack.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.firebase.auth.FirebaseAuth;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Minimal dashboard inspired by modern finance/productivity mobile UI patterns.
 * The existing MainActivity remains available for the mature case-detail flow.
 */
public class ModernHomeActivity extends Activity {
    private static final int NAVY = Color.rgb(8, 48, 88);
    private static final int NAVY_2 = Color.rgb(4, 35, 67);
    private static final int BG = Color.rgb(246, 248, 252);
    private static final int TEXT = Color.rgb(24, 34, 52);
    private static final int MUTED = Color.rgb(105, 117, 136);
    private static final int TEAL = Color.rgb(0, 184, 135);
    private JSONArray data = new JSONArray();

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout card() {
        LinearLayout c = vbox();
        c.setPadding(dp(18), dp(17), dp(18), dp(17));
        c.setBackground(round(Color.WHITE, 22));
        c.setElevation(dp(1));
        return c;
    }

    private android.graphics.drawable.GradientDrawable round(int color, float radius) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private void gap(LinearLayout p, int dp) {
        View s = new View(this);
        p.addView(s, new LinearLayout.LayoutParams(1, this.dp(dp)));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(NAVY_2);
        getWindow().setNavigationBarColor(NAVY_2);

        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            showLoginGate();
        } else {
            showDashboard();
        }
    }

    private void showLoginGate() {
        LinearLayout root = vbox();
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(24), dp(24), dp(24));
        root.setBackgroundColor(BG);

        LinearLayout c = card();
        TextView title = tv("RepoTrack", 30, NAVY, true);
        title.setGravity(Gravity.CENTER);
        c.addView(title, new LinearLayout.LayoutParams(-1, -2));
        gap(c, 5);
        TextView sub = tv("Secure team access", 14, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        c.addView(sub, new LinearLayout.LayoutParams(-1, -2));
        gap(c, 22);

        EditText email = field("Email");
        EditText password = field("Password");
        password.setInputType(0x81);
        c.addView(email);
        gap(c, 10);
        c.addView(password);
        gap(c, 14);

        TextView login = button("LOGIN", NAVY);
        c.addView(login, new LinearLayout.LayoutParams(-1, dp(50)));
        login.setOnClickListener(v -> {
            String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
            String p = password.getText().toString();
            if (e.isEmpty() || p.isEmpty()) {
                Toast.makeText(this, "Enter email and password", Toast.LENGTH_SHORT).show();
                return;
            }
            login.setEnabled(false);
            FirebaseAuth.getInstance().signInWithEmailAndPassword(e, p)
                    .addOnSuccessListener(x -> { login.setEnabled(true); showDashboard(); })
                    .addOnFailureListener(x -> {
                        login.setEnabled(true);
                        Toast.makeText(this, "Login failed: " + x.getMessage(), Toast.LENGTH_LONG).show();
                    });
        });
        root.addView(c, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(15);
        e.setPadding(dp(14), 0, dp(14), 0);
        e.setBackground(round(Color.rgb(247, 249, 252), 14));
        return e;
    }

    private TextView button(String label, int bg) {
        TextView b = tv(label, 13, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(bg, 16));
        return b;
    }

    private void showDashboard() {
        try { data = new RepoStore(this).load(); } catch (Exception ignored) { data = new JSONArray(); }

        LinearLayout root = vbox();
        root.setBackgroundColor(BG);

        LinearLayout header = vbox();
        header.setPadding(dp(20), dp(18), dp(20), dp(22));
        header.setBackground(round(NAVY, 0));
        LinearLayout top = hbox();
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleBox = vbox();
        titleBox.addView(tv("RepoTrack", 25, Color.WHITE, true));
        gap(titleBox, 4);
        titleBox.addView(tv("Repossession Management", 13, Color.rgb(194, 211, 230), false));
        top.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = tv("•••", 22, Color.WHITE, true);
        more.setGravity(Gravity.CENTER);
        top.addView(more, new LinearLayout.LayoutParams(dp(42), dp(42)));
        header.addView(top);
        gap(header, 24);
        header.addView(tv("Good to see you", 27, Color.WHITE, true));
        gap(header, 5);
        header.addView(tv("Choose your portfolio", 14, Color.rgb(210, 224, 240), false));
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = vbox();
        content.setPadding(dp(16), dp(16), dp(16), dp(22));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bankRow = hbox();
        LinearLayout hdfc = bankCard("HDFC", "REPO AGENT", "H", Color.rgb(225, 236, 250));
        LinearLayout bandhan = bankCard("BANDHAN", "COLLECTION", "B", Color.rgb(226, 249, 242));
        bankRow.addView(hdfc, new LinearLayout.LayoutParams(0, dp(104), 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(104), 1); bp.leftMargin = dp(10);
        bankRow.addView(bandhan, bp);
        content.addView(bankRow);
        gap(content, 14);

        LinearLayout total = card();
        total.addView(tv("TOTAL CASES", 12, MUTED, true));
        gap(total, 6);
        total.addView(tv(String.valueOf(data.length()), 34, TEXT, true));
        gap(total, 4);
        total.addView(tv("All active source records", 12.5f, MUTED, false));
        content.addView(total);
        total.setOnClickListener(v -> openCases());
        gap(content, 14);

        LinearLayout work = card();
        LinearLayout workTop = hbox();
        workTop.addView(tv("TODAY'S WORK", 17, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView arrow = tv("→", 22, TEAL, true); arrow.setGravity(Gravity.CENTER);
        workTop.addView(arrow, new LinearLayout.LayoutParams(dp(32), dp(32)));
        work.addView(workTop);
        gap(work, 14);
        LinearLayout stats = hbox();
        addSmallStat(stats, "WOFF", countBucket("WOFF"));
        addSmallStat(stats, "FLOW", countBucket("FLOW"));
        addSmallStat(stats, "BANDHAN", countPortfolio("BANDHAN"));
        work.addView(stats);
        content.addView(work);
        work.setOnClickListener(v -> openCases());
        gap(content, 14);

        LinearLayout action = buttonCard("OPEN ALL CASES", NAVY);
        content.addView(action);
        action.setOnClickListener(v -> openCases());
        gap(content, 10);
        TextView note = tv("Tap a number or portfolio to work with the underlying cases.", 11.5f, MUTED, false);
        note.setGravity(Gravity.CENTER);
        content.addView(note);

        root.addView(bottomBar());
        setContentView(root);

        hdfc.setOnClickListener(v -> openCases());
        bandhan.setOnClickListener(v -> openCases());
        more.setOnClickListener(v -> Toast.makeText(this, "More options are available in the full case workspace.", Toast.LENGTH_SHORT).show());
    }

    private LinearLayout bankCard(String name, String role, String mark, int tint) {
        LinearLayout c = card();
        c.setPadding(dp(13), dp(13), dp(13), dp(13));
        LinearLayout row = hbox(); row.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = tv(mark, 22, NAVY, true); icon.setGravity(Gravity.CENTER); icon.setBackground(round(tint, 15));
        row.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout text = vbox(); text.setPadding(dp(10), 0, 0, 0);
        text.addView(tv(name, 15, TEXT, true));
        gap(text, 4);
        text.addView(tv(role, 10.5f, MUTED, true));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(row);
        return c;
    }

    private void addSmallStat(LinearLayout p, String label, int value) {
        LinearLayout c = vbox();
        c.setPadding(dp(8), dp(4), dp(8), dp(4));
        c.addView(tv(label, 10, MUTED, true));
        gap(c, 5);
        c.addView(tv(String.valueOf(value), 20, TEXT, true));
        p.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private LinearLayout buttonCard(String label, int bg) {
        LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER);
        c.setPadding(dp(10), dp(16), dp(10), dp(16)); c.setBackground(round(bg, 17));
        c.addView(tv(label + "  →", 13, Color.WHITE, true));
        return c;
    }

    private LinearLayout bottomBar() {
        LinearLayout b = hbox(); b.setGravity(Gravity.CENTER); b.setPadding(dp(8), dp(10), dp(8), dp(10)); b.setBackground(round(NAVY_2, 0));
        addNav(b, "Home", true); addNav(b, "Cases", false); addNav(b, "Visits", false); addNav(b, "Reports", false); addNav(b, "More", false);
        return b;
    }

    private void addNav(LinearLayout p, String label, boolean selected) {
        TextView n = tv(label, 11.5f, selected ? TEAL : Color.WHITE, selected);
        n.setGravity(Gravity.CENTER); p.addView(n, new LinearLayout.LayoutParams(0, dp(40), 1));
        if (!selected && label.equals("Cases")) n.setOnClickListener(v -> openCases());
    }

    private void openCases() {
        startActivity(new Intent(this, MainActivity.class));
    }

    private int countBucket(String bucket) {
        int n = 0;
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            String v = first(o, "bucket", "bucketName", "bucketStatus");
            if (v.equalsIgnoreCase(bucket)) n++;
        }
        return n;
    }

    private int countPortfolio(String name) {
        int n = 0;
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            String v = first(o, "portfolio", "portfolioName", "portfolio_name");
            if (v.toUpperCase(Locale.ROOT).contains(name)) n++;
        }
        return n;
    }

    private String first(JSONObject o, String... keys) {
        for (String k : keys) {
            String v = o.optString(k, "").trim();
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    @Override public void onBackPressed() {
        super.onBackPressed();
    }
}
