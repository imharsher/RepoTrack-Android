package com.repotrack.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Build;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.window.OnBackInvokedDispatcher;
import android.window.OnBackInvokedCallback;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.ImageView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.Toast;
import android.app.AlertDialog;
import android.widget.CheckBox;
import android.text.InputType;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import android.text.Editable;
import android.text.TextWatcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

public class MainActivity extends Activity {
    private static final int NAVY = Color.rgb(5, 43, 82);
    private static final int NAVY_DARK = Color.rgb(3, 31, 60);
    private static final int TEAL = Color.rgb(0, 184, 135);
    private static final int BG = Color.rgb(246, 248, 252);
    private static final int CARD = Color.WHITE;
    private static final int TEXT = Color.rgb(23, 32, 51);
    private static final int MUTED = Color.rgb(105, 116, 134);
    private static final int BORDER = Color.rgb(229, 234, 241);

    private RepoStore store;
    private FirebaseSync cloudSync;
    private JSONArray data;
    private LinearLayout root;
    private LinearLayout content;
    private EditText search;
    private LinearLayout resultsContainer;
    private int topInset = 0;
    private int bottomInset = 0;

    // Screen navigation state. This keeps Android gesture/button back inside the
    // single-Activity screen flow instead of finishing the app.
    private static final int SCREEN_DASHBOARD = 0;
    private static final int SCREEN_ALL_CASES = 1;
    private static final int SCREEN_DETAILS = 2;
    private static final int SCREEN_TRACKING = 3;
    private static final int SCREEN_FIELD_MODE = 5;
    private int currentScreen = SCREEN_DASHBOARD;
    private int previousScreen = SCREEN_DASHBOARD;
    private JSONObject currentCase = null;
    private final OnBackInvokedCallback systemBackCallback = this::goBackInApp;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
    private Future<?> pendingSearch;
    private volatile int searchGeneration = 0;
    private FirebaseAuth auth;
    private JSONObject photoCase;
    private static final int REQUEST_VISIT_CAMERA = 102;
    private static final int REQUEST_VISIT_GALLERY = 103;

    private String currentUserEmail() {
        if (auth == null) return "";
        FirebaseUser u = auth.getCurrentUser();
        return u == null || u.getEmail() == null ? "" : u.getEmail().trim().toLowerCase(Locale.ROOT);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable bordered(int fill, int stroke, float radiusDp) {
        GradientDrawable g = rounded(fill, radiusDp);
        g.setStroke(dp(1), stroke);
        return g;
    }

    private void gap(LinearLayout parent, float heightDp) {
        Space s = new Space(this);
        parent.addView(s, new LinearLayout.LayoutParams(1, dp(heightDp)));
    }

    private void goBackInApp() {
        if (currentScreen == SCREEN_TRACKING) {
            if (currentCase != null) {
                showDetails(currentCase);
            } else {
                showDashboard();
            }
        } else if (currentScreen == SCREEN_DETAILS) {
            if (previousScreen == SCREEN_ALL_CASES) {
                showAllCases();
            } else {
                showDashboard();
            }
        } else if (currentScreen == SCREEN_ALL_CASES) {
            showDashboard();
        } else if (currentScreen == SCREEN_FIELD_MODE) {
            showDashboard();
        } else {
            // At the dashboard there is nowhere else inside the app to go.
            // Preserve normal Android behavior here.
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        goBackInApp();
    }

    private void registerSystemBackCallback() {
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    systemBackCallback
            );
        }
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(systemBackCallback);
        }
        ioExecutor.shutdownNow();
        searchExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureSystemBars();
        registerSystemBackCallback();
        data = new JSONArray();
        auth = FirebaseAuth.getInstance();
        showLoadingScreen();
        ioExecutor.execute(() -> {
            try {
                RepoStore loadedStore = new RepoStore(MainActivity.this);
                JSONArray loadedData = loadedStore.load();
                store = loadedStore;
                cloudSync = new FirebaseSync(MainActivity.this);
                runOnUiThread(() -> {
                    data = loadedData == null ? new JSONArray() : loadedData;
                    showEntryScreen();
                    cloudSync.start(data, new FirebaseSync.Callback() {
                        @Override public void onReady(JSONArray cloudData) {
                            runOnUiThread(() -> {
                                data = cloudData == null ? new JSONArray() : cloudData;
                                final JSONArray toSave = data;
                                ioExecutor.execute(() -> { try { store.save(toSave); } catch (Exception ignored) {} });
                                showEntryScreen();
                                cloudSync.listen(new FirebaseSync.Callback() {
                                    @Override public void onReady(JSONArray liveData) {
                                        runOnUiThread(() -> {
                                            data = liveData == null ? new JSONArray() : liveData;
                                            final JSONArray toSaveLive = data;
                                            // Writing to disk happens on a background thread on every realtime
                                            // update from Firebase, since this listener can fire frequently and a
                                            // synchronous write of the whole dataset would stall the UI thread.
                                            ioExecutor.execute(() -> { try { store.save(toSaveLive); } catch (Exception ignored) {} });
                                            // Keep the current screen stable while the user is typing or browsing.
                                            // Rebuilding the whole view tree on every Firebase update caused visible
                                            // input lag and could reset the search field. Data is still replaced live.
                                            if (currentScreen == SCREEN_DASHBOARD
                                                    && (search == null || (!search.hasFocus() && search.getText().length() == 0))) {
                                                showDashboard();
                                            }
                                        });
                                    }
                                    @Override public void onError(Exception e) {
                                        runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                                "Cloud sync error: " + e.getMessage(), Toast.LENGTH_LONG).show());
                                    }
                                });
                            });
                        }
                        @Override public void onError(Exception e) {
                            runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                    "Offline mode: cloud not available", Toast.LENGTH_LONG).show());
                        }
                    });
                });
            } catch (Throwable e) {
                runOnUiThread(() -> {
                    Toast.makeText(MainActivity.this, "Unable to load cases: " + e.getClass().getSimpleName(), Toast.LENGTH_LONG).show();
                    showDashboard();
                });
            }
        });
    }

    private void showEntryScreen() {
        if (auth == null) auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            showLoginScreen();
        } else {
            showDashboard();
        }
    }

    private void showLoginScreen() {
        currentScreen = SCREEN_DASHBOARD;
        previousScreen = SCREEN_DASHBOARD;
        hideKeyboard();
        root = vertical();
        root.setBackgroundColor(BG);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), topInset + dp(24), dp(24), bottomInset + dp(24));

        LinearLayout card = card();
        card.setPadding(dp(22), dp(28), dp(22), dp(22));
        card.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = text("RepoTrack", 30, NAVY, true);
        title.setGravity(Gravity.CENTER);
        card.addView(title, new LinearLayout.LayoutParams(-1, -2));
        gap(card, 5);
        TextView subtitle = text("Team Case Management", 15, MUTED, false);
        subtitle.setGravity(Gravity.CENTER);
        card.addView(subtitle, new LinearLayout.LayoutParams(-1, -2));
        gap(card, 24);

        EditText email = editableField("Email", "");
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = editableField("Password", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        card.addView(email);
        gap(card, 10);
        card.addView(password);
        gap(card, 14);

        TextView login = text("LOGIN", 14, Color.WHITE, true);
        login.setGravity(Gravity.CENTER);
        login.setBackground(rounded(NAVY, 14));
        login.setPadding(0, dp(14), 0, dp(14));
        card.addView(login, new LinearLayout.LayoutParams(-1, -2));
        gap(card, 10);

        TextView reset = text("Forgot password?", 12.5f, TEAL, true);
        reset.setGravity(Gravity.CENTER);
        card.addView(reset, new LinearLayout.LayoutParams(-1, -2));
        gap(card, 14);

        TextView info = text("Use the Email/Password account created in Firebase Authentication.", 11.5f, MUTED, false);
        info.setGravity(Gravity.CENTER);
        card.addView(info, new LinearLayout.LayoutParams(-1, -2));
        gap(card, 14);

        TextView offline = text("Continue in Offline Mode", 13, TEAL, true);
        offline.setGravity(Gravity.CENTER);
        offline.setPadding(0, dp(8), 0, dp(8));
        card.addView(offline, new LinearLayout.LayoutParams(-1, -2));
        offline.setOnClickListener(v -> showDashboard());

        root.addView(card, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        login.setOnClickListener(v -> {
            if (auth == null) auth = FirebaseAuth.getInstance();
            String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
            String pass = password.getText().toString();
            if (e.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
                Toast.makeText(this, "Enter a valid email address", Toast.LENGTH_SHORT).show();
                return;
            }
            if (pass.isEmpty()) {
                Toast.makeText(this, "Enter your password", Toast.LENGTH_SHORT).show();
                return;
            }
            login.setEnabled(false);
            login.setText("SIGNING IN…");
            auth.signOut();
            auth.signInWithEmailAndPassword(e, pass)
                    .addOnSuccessListener(result -> {
                        login.setEnabled(true);
                        login.setText("LOGIN");
                        Toast.makeText(this, "Signed in successfully", Toast.LENGTH_SHORT).show();
                        showDashboard();
                    })
                    .addOnFailureListener(err -> {
                        login.setEnabled(true);
                        login.setText("LOGIN");
                        new AlertDialog.Builder(this)
                                .setTitle("Login failed")
                                .setMessage(friendlyAuthError(err) + "\n\nEnable Authentication → Sign-in method → Email/Password and create this user under Authentication → Users.")
                                .setPositiveButton("OK", null)
                                .show();
                    });
        });

        reset.setOnClickListener(v -> {
            String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (e.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
                Toast.makeText(this, "Enter your email first", Toast.LENGTH_SHORT).show();
                return;
            }
            auth.sendPasswordResetEmail(e)
                    .addOnSuccessListener(unused -> Toast.makeText(this, "Password reset email sent", Toast.LENGTH_LONG).show())
                    .addOnFailureListener(err -> Toast.makeText(this, "Password reset failed: " + friendlyAuthError(err), Toast.LENGTH_LONG).show());
        });
    }

    private void showLoadingScreen() {
        root = vertical();
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(BG);
        root.setPadding(dp(24), topInset, dp(24), bottomInset);
        TextView title = text("RepoTrack", 28, NAVY, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        gap(root, 10);
        TextView loading = text("Loading cases…", 15, MUTED, false);
        loading.setGravity(Gravity.CENTER);
        root.addView(loading, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
    }


    private void configureSystemBars() {
        Window w = getWindow();
        w.setStatusBarColor(NAVY_DARK);
        w.setNavigationBarColor(NAVY_DARK);
        w.getDecorView().setSystemUiVisibility(0);
        w.getDecorView().setOnApplyWindowInsetsListener((v, insets) -> {
            WindowInsets i = insets;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                topInset = i.getInsets(WindowInsets.Type.statusBars()).top;
                bottomInset = i.getInsets(WindowInsets.Type.navigationBars()).bottom;
            } else {
                topInset = i.getSystemWindowInsetTop();
                bottomInset = i.getSystemWindowInsetBottom();
            }
            if (root != null) {
                root.setPadding(0, topInset, 0, bottomInset);
            }
            return insets;
        });
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout card() {
        LinearLayout c = vertical();
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setBackground(rounded(CARD, 18));
        c.setElevation(dp(1));
        return c;
    }

    private LinearLayout horizontal() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private void showDashboard() {
        currentScreen = SCREEN_DASHBOARD;
        previousScreen = SCREEN_DASHBOARD;
        currentCase = null;
        root = vertical();
        root.setBackgroundColor(BG);
        root.setPadding(0, topInset, 0, bottomInset);

        LinearLayout header = vertical();
        header.setPadding(dp(16), dp(14), dp(16), dp(20));
        header.setBackground(rounded(NAVY, 0));

        LinearLayout toolbar = horizontal();
        toolbar.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout brand = vertical();
        TextView logo = text("RepoTrack", 23, Color.WHITE, true);
        TextView sub = text("Repossession Management", 12.5f, Color.rgb(190, 207, 225), false);
        brand.addView(logo);
        gap(brand, 3);
        brand.addView(sub);
        toolbar.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));

        TextView addTop = text("+  Add Case", 13, Color.WHITE, true);
        addTop.setGravity(Gravity.CENTER);
        addTop.setBackground(rounded(TEAL, 14));
        toolbar.addView(addTop, new LinearLayout.LayoutParams(dp(108), dp(44)));
        addTop.setOnClickListener(v -> Toast.makeText(this, "Use Import Excel to add or update cases.", Toast.LENGTH_SHORT).show());

        header.addView(toolbar);
        gap(header, 18);

        TextView welcome = text("Welcome back", 25, Color.WHITE, true);
        TextView welcomeSub = text("Search by Loan A/C or Registration Number to find a case fast.", 13, Color.rgb(210, 222, 236), false);
        header.addView(welcome);
        gap(header, 4);
        header.addView(welcomeSub);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = vertical();
        content.setPadding(dp(10), dp(10), dp(10), dp(18));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout searchCard = card();
        TextView qTitle = text("Quick Search", 20, TEXT, true);
        TextView qSub = text("Search by Loan A/C or Registration Number", 13, MUTED, false);
        searchCard.addView(qTitle);
        gap(searchCard, 6);
        searchCard.addView(qSub);
        gap(searchCard, 10);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setTextColor(TEXT);
        search.setHintTextColor(Color.rgb(145, 153, 166));
        search.setHint("Loan A/C or Registration Number");
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setBackground(rounded(Color.rgb(247, 249, 252), 12));
        searchCard.addView(search, new LinearLayout.LayoutParams(-1, dp(50)));

        TextView searchHint = text("Enter at least 3 characters to search", 11.5f, MUTED, false);
        searchHint.setPadding(dp(4), dp(7), 0, 0);
        searchCard.addView(searchHint);
        content.addView(searchCard);
        gap(content, 12);

        LinearLayout metrics = vertical();
        LinearLayout row1 = horizontal();
        LinearLayout totalMetric = metric("Total Cases", formatInt(data.length()), "All time", Color.rgb(234, 243, 255), Color.rgb(25, 105, 190));
        LinearLayout woffMetric = metric("WOFF Cases", formatInt(countBucket("WOFF")), percent(countBucket("WOFF"), data.length()), Color.rgb(255, 246, 232), Color.rgb(220, 137, 0));
        row1.addView(totalMetric, weightedParams(true));
        row1.addView(woffMetric, weightedParams(false));
        totalMetric.setOnClickListener(v -> showAllCases());
        woffMetric.setOnClickListener(v -> showCaseList(filterBucket(data, "WOFF"), "WOFF Cases", ""));
        metrics.addView(row1);
        gap(metrics, 10);
        LinearLayout row2 = horizontal();
        LinearLayout flowMetric = metric("FLOW Cases", formatInt(countBucket("FLOW")), percent(countBucket("FLOW"), data.length()), Color.rgb(233, 250, 245), Color.rgb(0, 148, 108));
        LinearLayout posMetric = metric("Outstanding Principal", formatMoney(sumPos()), "All portfolios", Color.rgb(243, 238, 255), Color.rgb(100, 73, 202));
        row2.addView(flowMetric, weightedParams(true));
        row2.addView(posMetric, weightedParams(false));
        flowMetric.setOnClickListener(v -> showCaseList(filterBucket(data, "FLOW"), "FLOW Cases", ""));
        posMetric.setOnClickListener(v -> showAllCases());
        metrics.addView(row2);
        content.addView(metrics);
        gap(content, 12);

        LinearLayout distribution = card();
        distribution.addView(text("Case Breakdown", 20, TEXT, true));
        gap(distribution, 12);
        addDistribution(distribution, "By Bucket", "WOFF", countBucket("WOFF"), "FLOW", countBucket("FLOW"));
        gap(distribution, 14);
        addDistribution(distribution, "By Product", "Two Wheeler", countProduct("TWO WHEELER LOAN"), "Other", data.length() - countProduct("TWO WHEELER LOAN"));
        content.addView(distribution);
        gap(content, 12);

        LinearLayout fieldCard = card();
        fieldCard.addView(text("Field Recovery Center", 19, TEXT, true));
        gap(fieldCard, 6);
        fieldCard.addView(text("Priority scoring • visits • calling • navigation • follow-ups", 11.5f, MUTED, false));
        gap(fieldCard, 10);
        LinearLayout fieldRow = horizontal();
        TextView fieldMode = actionButton("FIELD MODE");
        TextView follow = actionButton("FOLLOW-UPS");
        fieldRow.addView(fieldMode, weightedParams(true));
        fieldRow.addView(follow, weightedParams(false));
        fieldCard.addView(fieldRow);
        gap(fieldCard, 8);
        LinearLayout perf = horizontal();
        LinearLayout highPriorityMetric = metric("High Priority", formatInt(countHighPriority(data)), "Visit first", Color.WHITE, Color.rgb(210, 76, 58));
        LinearLayout repoMetric = metric("Repossessed", formatInt(countRepossessed(data)), percent(countRepossessed(data), data.length()), Color.WHITE, Color.rgb(0, 148, 108));
        perf.addView(highPriorityMetric, weightedParams(true));
        perf.addView(repoMetric, weightedParams(false));
        fieldCard.addView(perf);
        highPriorityMetric.setOnClickListener(v -> showCaseList(filterHighPriority(data), "High Priority Cases", ""));
        repoMetric.setOnClickListener(v -> showCaseList(filterRepossessed(data), "Repossessed Cases", ""));
        content.addView(fieldCard);
        gap(content, 12);
        fieldMode.setOnClickListener(v -> showFieldMode(data, "FIELD MODE"));
        follow.setOnClickListener(v -> showFollowUpCenter(data));

        LinearLayout actions = card();
        actions.addView(text("Quick Actions", 20, TEXT, true));
        gap(actions, 9);
        LinearLayout actionRow = horizontal();
        TextView importBtn = actionButton("▣  Import Excel");
        TextView exportBtn = actionButton("▣  Export Excel");
        actionRow.addView(importBtn, weightedParams(true));
        actionRow.addView(exportBtn, weightedParams(false));
        actions.addView(actionRow);
        content.addView(actions);
        gap(content, 8);

        LinearLayout teamCard = card();
        LinearLayout teamTop = horizontal();
        String signed = currentUserEmail();
        teamTop.addView(text(signed.isEmpty() ? "Team access: Guest" : "Signed in: " + signed, 13, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView login = actionButton(signed.isEmpty() ? "TEAM LOGIN" : "SIGN OUT");
        teamTop.addView(login, new LinearLayout.LayoutParams(dp(112), dp(40)));
        teamCard.addView(teamTop);
        gap(teamCard, 8);
        LinearLayout teamActions = horizontal();
        TextView myCases = actionButton("MY CASES");
        TextView assignHint = text("Assign cases to team members and use My Cases to see your workload.", 11.5f, MUTED, false);
        teamActions.addView(myCases, new LinearLayout.LayoutParams(dp(110), dp(40)));
        teamActions.addView(assignHint, new LinearLayout.LayoutParams(0, -2, 1));
        teamCard.addView(teamActions);
        content.addView(teamCard);
        gap(content, 8);
        login.setOnClickListener(v -> { if (currentUserEmail().isEmpty()) showLoginScreen(); else signOut(); });
        myCases.setOnClickListener(v -> {
            if (currentUserEmail().isEmpty()) {
                Toast.makeText(this, "Sign in first to use My Cases", Toast.LENGTH_SHORT).show();
                showLoginScreen();
            } else showAssignedCases();
        });

        resultsContainer = vertical();
        content.addView(resultsContainer);

        TextView allCases = text("VIEW ALL CASES  →", 13, Color.WHITE, true);
        allCases.setGravity(Gravity.CENTER);
        allCases.setBackground(rounded(NAVY, 14));
        allCases.setPadding(0, dp(13), 0, dp(13));
        content.addView(allCases);
        gap(content, 8);
        allCases.setOnClickListener(v -> showAllCases());

        root.addView(bottomNavigation());
        setContentView(root);

        importBtn.setOnClickListener(v -> pickExcel());
        exportBtn.setOnClickListener(v -> exportExcel());

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) { updateSearchResults(s.toString().trim()); }
            @Override public void afterTextChanged(Editable s) { }
        });

        search.setOnEditorActionListener((v, actionId, event) -> {
            if (search.getText().length() >= 3) {
                hideKeyboard();
                updateSearchResults(search.getText().toString().trim());
            }
            return false;
        });
    }

    private LinearLayout.LayoutParams weightedParams(boolean first) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1f);
        if (first) p.setMargins(0, 0, dp(5), 0);
        else p.setMargins(dp(5), 0, 0, 0);
        return p;
    }

    private LinearLayout metric(String title, String value, String sub, int ignoredBg, int accent) {
        LinearLayout c = card();
        c.setPadding(dp(14), dp(13), dp(14), dp(13));
        c.addView(text(title, 12.5f, MUTED, false));
        gap(c, 5);
        c.addView(text(value, 21, TEXT, true));
        gap(c, 4);
        c.addView(text(sub, 11.5f, accent, false));
        return c;
    }

    private void addDistribution(LinearLayout parent, String title, String a, int av, String b, int bv) {
        parent.addView(text(title, 14, TEXT, true));
        gap(parent, 6);
        LinearLayout line = horizontal();
        LinearLayout left = vertical();
        left.addView(text(a + "  " + formatInt(av), 14, TEXT, true));
        gap(left, 3);
        left.addView(text(percent(av, data.length()), 11.5f, MUTED, false));
        line.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout right = vertical();
        right.setGravity(Gravity.END);
        right.addView(text(b + "  " + formatInt(bv), 14, TEXT, true));
        gap(right, 3);
        TextView rp = text(percent(bv, data.length()), 11.5f, MUTED, false);
        rp.setGravity(Gravity.END);
        right.addView(rp);
        line.addView(right, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(line);

        // Every dashboard distribution is a live drill-down. Tap either side
        // to see the exact cases behind the number.
        left.setPadding(dp(4), dp(5), dp(4), dp(5));
        right.setPadding(dp(4), dp(5), dp(4), dp(5));
        left.setBackground(bordered(Color.rgb(250,252,255), BORDER, 10));
        right.setBackground(bordered(Color.rgb(250,252,255), BORDER, 10));
        if ("By Bucket".equals(title)) {
            left.setOnClickListener(v -> showCaseList(filterBucket(data, a), a + " Cases", ""));
            right.setOnClickListener(v -> showCaseList(filterBucket(data, b), b + " Cases", ""));
        } else if ("By Product".equals(title)) {
            left.setOnClickListener(v -> showCaseList(filterProduct(data, a), a + " Cases", ""));
            right.setOnClickListener(v -> {
                JSONArray other = new JSONArray();
                for(int i=0;i<data.length();i++){ JSONObject o=data.optJSONObject(i); if(o!=null && !safe(o,"product").toUpperCase(Locale.ROOT).contains(a.toUpperCase(Locale.ROOT))) other.put(o); }
                showCaseList(other, b + " Cases", "");
            });
        }
    }

    private TextView actionButton(String label) {
        TextView t = text(label, 13, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(bordered(Color.rgb(247, 249, 252), BORDER, 12));
        t.setPadding(dp(6), dp(12), dp(6), dp(12));
        return t;
    }

    private LinearLayout bottomNavigation() {
        LinearLayout nav = horizontal();
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(6), dp(5), dp(6), dp(5));
        nav.setBackground(rounded(NAVY, 0));
        String[] labels = {"⌂\nDashboard", "▤\nCases", "◷\nFollow-ups", "▥\nReports", "•••\nMore"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView item = text(labels[i], 11, i == 0 ? TEAL : Color.WHITE, true);
            item.setGravity(Gravity.CENTER);
            item.setLineSpacing(0, 0.9f);
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(56), 1));
            item.setOnClickListener(v -> {
                if (index == 1) {
                    showAllCases();
                } else if (index == 2) {
                    showFollowUpCenter(data);
                } else if (index > 2) {
                    Toast.makeText(this, "Reports and More are coming in the next RepoTrack update.", Toast.LENGTH_SHORT).show();
                }
            });
        }
        return nav;
    }

    private void showLoginDialog() {
        if (auth == null) auth = FirebaseAuth.getInstance();
        LinearLayout box = vertical();
        box.setPadding(dp(20), dp(4), dp(20), 0);
        EditText email = editableField("Email", "");
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = editableField("Password", "");
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(email);
        gap(box, 8);
        box.addView(password);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("RepoTrack Team Login")
                .setMessage("Sign in with an Email/Password account created in Firebase Authentication.")
                .setView(box)
                .setNeutralButton("Reset Password", null)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign In", null)
                .create();
        dialog.setOnShowListener(v -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(x -> {
                String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
                if (e.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
                    Toast.makeText(this, "Enter a valid email first", Toast.LENGTH_SHORT).show();
                    return;
                }
                auth.sendPasswordResetEmail(e)
                        .addOnSuccessListener(unused -> Toast.makeText(this, "Password reset email sent to " + e, Toast.LENGTH_LONG).show())
                        .addOnFailureListener(err -> Toast.makeText(this, "Password reset failed: " + friendlyAuthError(err), Toast.LENGTH_LONG).show());
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
                String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
                String pass = password.getText().toString();
                if (e.isEmpty() || !android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
                    Toast.makeText(this, "Enter a valid email address", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (pass.isEmpty()) {
                    Toast.makeText(this, "Enter your password", Toast.LENGTH_SHORT).show();
                    return;
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                // Clear any stale session before starting a fresh email/password sign-in.
                auth.signOut();
                auth.signInWithEmailAndPassword(e, pass)
                        .addOnSuccessListener(result -> {
                            dialog.dismiss();
                            Toast.makeText(this, "Signed in successfully", Toast.LENGTH_SHORT).show();
                            showDashboard();
                        })
                        .addOnFailureListener(err -> {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                            new AlertDialog.Builder(this)
                                    .setTitle("Login failed")
                                    .setMessage(friendlyAuthError(err) + "\n\nFirebase account setup: Authentication → Sign-in method → Email/Password must be enabled, and this exact email must exist under Authentication → Users.")
                                    .setPositiveButton("OK", null)
                                    .show();
                        });
            });
        });
        dialog.show();
    }

    private String friendlyAuthError(Exception err) {
        String code = "";
        if (err instanceof com.google.firebase.auth.FirebaseAuthException) {
            code = ((com.google.firebase.auth.FirebaseAuthException) err).getErrorCode();
        }
        if (code == null) code = "";
        switch (code) {
            case "ERROR_INVALID_EMAIL":
                return "The email address is not valid.";
            case "ERROR_USER_NOT_FOUND":
                return "No Firebase account exists for this email.";
            case "ERROR_WRONG_PASSWORD":
            case "ERROR_INVALID_CREDENTIAL":
            case "ERROR_INVALID_LOGIN_CREDENTIAL":
                return "The email or password is incorrect.";
            case "ERROR_USER_DISABLED":
                return "This Firebase account has been disabled.";
            case "ERROR_OPERATION_NOT_ALLOWED":
                return "Email/Password sign-in is not enabled in Firebase Authentication.";
            case "ERROR_TOO_MANY_REQUESTS":
                return "Too many login attempts. Please wait a while and try again.";
            case "ERROR_NETWORK_REQUEST_FAILED":
                return "Network connection failed. Check internet access and try again.";
            default:
                String msg = err == null ? "Unknown authentication error." : err.getMessage();
                return msg == null || msg.trim().isEmpty() ? "Unknown authentication error." : msg;
        }
    }

    private void signOut() {
        if (auth != null) auth.signOut();
        Toast.makeText(this, "Signed out", Toast.LENGTH_SHORT).show();
        showLoginScreen();
    }

    private void showAssignedCases() {
        String email = currentUserEmail();
        if (email.isEmpty()) {
            showLoginScreen();
            return;
        }
        JSONArray assigned = new JSONArray();
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            if (safe(o, "assignedTo").trim().equalsIgnoreCase(email)) assigned.put(o);
        }
        showCaseList(assigned, "My Cases", email);
    }

    private void showCaseList(JSONArray source, String titleText, String subtitle) {
        if (currentScreen != SCREEN_ALL_CASES) previousScreen = currentScreen;
        currentScreen = SCREEN_ALL_CASES;
        hideKeyboard();
        root = vertical();
        root.setBackgroundColor(BG);
        root.setPadding(0, topInset, 0, bottomInset);
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(10), dp(16), dp(10));
        bar.setBackground(rounded(NAVY, 0));
        TextView back = text("‹", 38, Color.WHITE, false);
        back.setGravity(Gravity.CENTER);
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(46)));
        LinearLayout title = vertical();
        title.addView(text(titleText, 19, Color.WHITE, true));
        gap(title, 2);
        title.addView(text(formatInt(source.length()) + " cases available", 11.5f, Color.rgb(194, 211, 229), false));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);
        back.setOnClickListener(v -> goBackInApp());
        LinearLayout body = vertical();
        body.setPadding(dp(10), dp(10), dp(10), dp(16));
        EditText caseSearch = new EditText(this);
        caseSearch.setSingleLine(true);
        caseSearch.setTextSize(16);
        caseSearch.setTextColor(TEXT);
        caseSearch.setHintTextColor(Color.rgb(145, 153, 166));
        caseSearch.setHint("Search Loan A/C, Registration, Customer or Model");
        caseSearch.setPadding(dp(14), 0, dp(14), 0);
        caseSearch.setBackground(rounded(Color.WHITE, 12));
        body.addView(caseSearch, new LinearLayout.LayoutParams(-1, dp(50)));
        gap(body, 8);
        TextView count = text("Showing all " + formatInt(source.length()) + " cases", 12, MUTED, false);
        body.addView(count);
        gap(body, 6);
        RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        AllCasesAdapter adapter = new AllCasesAdapter(source, "");
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@androidx.annotation.NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy <= 0) return;
                LinearLayoutManager lm = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (lm != null && lm.findLastVisibleItemPosition() >= adapter.getItemCount() - 12) adapter.loadNextPage();
            }
        });
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        caseSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int before, int count2) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count2) {
                String q = s.toString().trim();
                adapter.setQuery(q);
                count.setText(q.isEmpty() ? "Showing all " + formatInt(source.length()) + " cases" : formatInt(adapter.totalMatches()) + " matching cases");
            }
            @Override public void afterTextChanged(Editable e) { }
        });
    }

    private void showFieldMode(JSONArray source, String titleText) {
        currentScreen = SCREEN_FIELD_MODE;
        previousScreen = SCREEN_DASHBOARD;
        root = vertical(); root.setBackgroundColor(BG); root.setPadding(0, topInset, 0, bottomInset);
        LinearLayout bar = horizontal(); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(10), dp(10), dp(16), dp(10)); bar.setBackground(rounded(NAVY,0));
        TextView back = text("‹",38,Color.WHITE,false); back.setGravity(Gravity.CENTER); bar.addView(back,new LinearLayout.LayoutParams(dp(44),dp(46)));
        LinearLayout tt=vertical(); tt.addView(text(titleText,19,Color.WHITE,true)); tt.addView(text("Priority • Call • Navigate • Visit",11.5f,Color.rgb(194,211,229),false)); bar.addView(tt,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(bar); back.setOnClickListener(v -> showDashboard());
        ScrollView scroll=new ScrollView(this); LinearLayout body=vertical(); body.setPadding(dp(10),dp(10),dp(10),dp(18)); scroll.addView(body); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body.addView(text("Start with the highest-priority cases",16,TEXT,true)); gap(body,8);
        List<JSONObject> sorted=new ArrayList<>(); for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i); if(o!=null)sorted.add(o);} sorted.sort((a,b)->Integer.compare(priorityScore(b),priorityScore(a)));
        int limit=Math.min(25,sorted.size());
        for(int i=0;i<limit;i++) addFieldCaseCard(body,sorted.get(i));
        root.addView(bottomNavigation()); setContentView(root);
    }

    private void addFieldCaseCard(LinearLayout body, JSONObject o) {
        LinearLayout c=card(); LinearLayout top=horizontal();
        top.addView(text(safe(o,"customer").isEmpty()?"Unknown Customer":safe(o,"customer"),16,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        TextView score=tag("PRIORITY "+priorityScore(o),Color.rgb(255,239,236),Color.rgb(180,55,40)); top.addView(score,new LinearLayout.LayoutParams(dp(120),dp(32)));
        c.addView(top); gap(c,5); c.addView(text("Loan: "+safe(o,"loan")+"  •  "+safe(o,"reg"),12,MUTED,false)); gap(c,4);
        c.addView(text("Bucket: "+safe(o,"bucket")+"  •  POS: "+formatMoney(parseNum(o.optString("pos"))),12,TEXT,true)); gap(c,8);
        LinearLayout actions=horizontal(); TextView call=actionButton("CALL"); TextView nav=actionButton("NAVIGATE"); TextView visit=actionButton("VISIT");
        actions.addView(call,weightedParams(true)); actions.addView(nav,weightedParams(false)); actions.addView(visit,weightedParams(false)); c.addView(actions); body.addView(c); gap(body,8);
        call.setOnClickListener(v->callCustomer(o));
        nav.setOnClickListener(v->navigateToCase(o));
        visit.setOnClickListener(v->showVisitReport(o));
        c.setOnClickListener(v->showDetails(o));
    }

    private void navigateToCase(JSONObject o) {
        String address=safe(o,"address"); if(address.isEmpty()){Toast.makeText(this,"No address available for navigation",Toast.LENGTH_SHORT).show();return;}
        try { Intent i=new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="+Uri.encode(address))); startActivity(i); } catch(Exception e){ Toast.makeText(this,"No map application available",Toast.LENGTH_SHORT).show(); }
    }

    private void showVisitReport(JSONObject o) {
        LinearLayout box=vertical(); box.setPadding(dp(18),dp(4),dp(18),0);
        RadioGroup group=new RadioGroup(this);
        String[] results={"Customer Available","Customer Not Available","Vehicle Found","Vehicle Not Found","Payment Promise","Repossessed"};
        for(String r:results){RadioButton rb=new RadioButton(this); rb.setText(r); group.addView(rb);} box.addView(group); gap(box,8); EditText remarks=editableField("Remarks",safe(o,"remarks")); box.addView(remarks);
        new AlertDialog.Builder(this).setTitle("Complete Field Visit").setView(box).setPositiveButton("SAVE VISIT",(d,w)->{
            String result=""; for(int i=0;i<group.getChildCount();i++){RadioButton rb=(RadioButton)group.getChildAt(i);if(rb.isChecked()){result=rb.getText().toString();break;}}
            try { if(!result.isEmpty()) o.put("status",result); o.put("remarks",remarks.getText().toString().trim()); o.put("lastFollow",new java.text.SimpleDateFormat("dd MMM yyyy HH:mm",Locale.US).format(new java.util.Date())); o.put("updatedAt",String.valueOf(System.currentTimeMillis())); o.put("updatedBy",currentUserEmail()); ioExecutor.execute(() -> { try { store.save(data); } catch (Exception ignored) {} }); if(cloudSync!=null)cloudSync.upsertCase(o); Toast.makeText(this,"Visit saved",Toast.LENGTH_SHORT).show(); showDetails(o); } catch(Exception e){Toast.makeText(this,"Could not save visit",Toast.LENGTH_SHORT).show();}
        }).setNegativeButton("CANCEL",null).show();
    }

    private void showFollowUpCenter(JSONArray source) {
        currentScreen=SCREEN_ALL_CASES; previousScreen=SCREEN_DASHBOARD;
        JSONArray due=new JSONArray(); JSONArray overdue=new JSONArray();
        String today=new java.text.SimpleDateFormat("dd MMM yyyy",Locale.US).format(new java.util.Date());
        for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o==null)continue;String n=safe(o,"nextFollow");if(n.isEmpty())continue;if(n.toLowerCase(Locale.ROOT).contains(today.toLowerCase(Locale.ROOT)))due.put(o);else overdue.put(o);}
        LinearLayout box=vertical(); box.setPadding(dp(18),dp(18),dp(18),dp(18)); box.addView(text("Follow-up Center",22,TEXT,true)); gap(box,6); box.addView(text("Today: "+formatInt(due.length())+"  •  Other scheduled: "+formatInt(overdue.length()),13,MUTED,false)); gap(box,12); TextView todayBtn=actionButton("TODAY'S FOLLOW-UPS"); TextView allBtn=actionButton("ALL SCHEDULED FOLLOW-UPS"); box.addView(todayBtn); gap(box,8); box.addView(allBtn);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(box).setNegativeButton("CLOSE",null).create(); todayBtn.setOnClickListener(v->{dialog.dismiss();showCaseList(due,"Today's Follow-ups","");}); allBtn.setOnClickListener(v->{dialog.dismiss();showCaseList(overdue,"Scheduled Follow-ups","");}); dialog.show();
    }

    private void showAllCases() {
        showCaseList(data, "All Cases", "");
    }

    private void updateSearchResults(String q) {
        if (resultsContainer == null) return;
        final String query = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        final int generation = ++searchGeneration;
        if (pendingSearch != null) pendingSearch.cancel(true);
        if (query.length() < 3) {
            resultsContainer.removeAllViews();
            return;
        }
        final JSONArray snapshot = data;
        pendingSearch = searchExecutor.submit(() -> {
            try {
                List<JSONObject> found = new ArrayList<>(10);
                for (int i = 0; i < snapshot.length(); i++) {
                    if (Thread.currentThread().isInterrupted()) return;
                    JSONObject o = snapshot.optJSONObject(i);
                    if (o == null) continue;
                    String loan = o.optString("loan", "").trim().toLowerCase(Locale.ROOT);
                    String reg = o.optString("reg", "").trim().toLowerCase(Locale.ROOT);
                    if (loan.equals(query) || reg.equals(query)) {
                        found.add(o);
                        break;
                    }
                    if ((loan.contains(query) || reg.contains(query)) && found.size() < 10) {
                        found.add(o);
                    }
                }
                runOnUiThread(() -> {
                    if (generation != searchGeneration) return;
                    renderSearchResults(query, found);
                });
            } catch (Exception ignored) { }
        });
    }

    private void renderSearchResults(String query, List<JSONObject> found) {
        if (search == null || !search.getText().toString().trim().toLowerCase(Locale.ROOT).equals(query)) return;
        if (resultsContainer == null) return;
        resultsContainer.removeAllViews();

        LinearLayout heading = horizontal();
        heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = text(found.size() + " Search Result" + (found.size() == 1 ? "" : "s"), 18, TEXT, true);
        heading.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        TextView clear = text("Clear", 12, TEAL, true);
        heading.addView(clear, new LinearLayout.LayoutParams(dp(50), -2));
        clear.setGravity(Gravity.END);
        clear.setOnClickListener(v -> search.setText(""));
        resultsContainer.addView(heading);
        gap(resultsContainer, 8);

        if (found.isEmpty()) {
            LinearLayout empty = card();
            empty.setGravity(Gravity.CENTER);
            empty.addView(text("No matching case found", 16, TEXT, true));
            gap(empty, 5);
            empty.addView(text("Try the full Loan A/C or Registration Number.", 12, MUTED, false));
            resultsContainer.addView(empty);
            return;
        }
        for (JSONObject o : found) {
            resultsContainer.addView(searchResultCard(o));
            gap(resultsContainer, 9);
        }
    }

    private LinearLayout searchResultCard(JSONObject o) {
        LinearLayout c = card();
        c.setBackground(bordered(Color.WHITE, BORDER, 18));

        LinearLayout top = horizontal();
        LinearLayout names = vertical();
        String customer = o.optString("customer", "Unknown Customer");
        names.addView(text(customer, 18, TEXT, true));
        gap(names, 3);
        names.addView(text("Loan A/C: " + safe(o, "loan"), 12, MUTED, false));
        top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));

        TextView bucket = text(safe(o, "bucket"), 11, NAVY, true);
        bucket.setGravity(Gravity.CENTER);
        bucket.setPadding(dp(10), dp(6), dp(10), dp(6));
        bucket.setBackground(rounded(Color.rgb(235, 244, 255), 20));
        top.addView(bucket, new LinearLayout.LayoutParams(-2, dp(32)));
        c.addView(top);
        gap(c, 12);

        LinearLayout infoGrid = horizontal();
        infoGrid.addView(fieldMini("Portfolio", safe(o, "portfolio")), weightedParams(true));
        infoGrid.addView(fieldMini("POS", formatMoney(parseNum(o.optString("pos")))), weightedParams(false));
        c.addView(infoGrid);
        gap(c, 9);

        // One-tap calling from search results. ACTION_DIAL opens the phone
        // app without requiring a CALL_PHONE runtime permission.
        TextView call = text("CALL CUSTOMER  ☎", 13, Color.WHITE, true);
        call.setGravity(Gravity.CENTER);
        call.setPadding(0, dp(11), 0, dp(11));
        call.setBackground(rounded(TEAL, 14));
        c.addView(call);
        call.setOnClickListener(v -> callCustomer(o));
        gap(c, 10);
        infoGrid = horizontal();
        infoGrid.addView(fieldMini("Registration", safe(o, "reg")), weightedParams(true));
        infoGrid.addView(fieldMini("Model", safe(o, "modelName")), weightedParams(false));
        c.addView(infoGrid);
        gap(c, 10);
        infoGrid = horizontal();
        infoGrid.addView(fieldMini("Engine", safe(o, "engine")), weightedParams(true));
        infoGrid.addView(fieldMini("Chassis", safe(o, "chassis")), weightedParams(false));
        c.addView(infoGrid);
        gap(c, 9);
        String tracking = trackingSummary(o);
        TextView trackingText = text(tracking, 11.5f, trackingColor(o), true);
        trackingText.setPadding(dp(10), dp(7), dp(10), dp(7));
        trackingText.setBackground(rounded(trackingBackground(o), 12));
        c.addView(trackingText);
        gap(c, 12);

        TextView open = text("VIEW FULL DETAILS  →", 13, TEAL, true);
        open.setGravity(Gravity.END);
        c.addView(open);
        c.setOnClickListener(v -> showDetails(o));
        open.setOnClickListener(v -> showDetails(o));
        return c;
    }

    private LinearLayout fieldMini(String label, String value) {
        LinearLayout box = vertical();
        TextView l = text(label, 10.5f, MUTED, false);
        TextView v = text(value.isEmpty() ? "—" : value, 12.5f, TEXT, true);
        v.setMaxLines(2);
        box.addView(l);
        gap(box, 3);
        box.addView(v);
        return box;
    }

    private void logCall(JSONObject o) {
        try { JSONArray a=o.optJSONArray("callHistory"); if(a==null)a=new JSONArray(); a.put(new java.text.SimpleDateFormat("dd MMM yyyy HH:mm",Locale.US).format(new java.util.Date())); o.put("callHistory",a); o.put("updatedAt",String.valueOf(System.currentTimeMillis())); o.put("updatedBy",currentUserEmail()); ioExecutor.execute(() -> { try { store.save(data); } catch (Exception ignored) {} }); if(cloudSync!=null)cloudSync.upsertCase(o); } catch(Exception ignored) {}
    }

    private void callCustomer(JSONObject o) {
        String phone = safe(o, "mobile");
        if (phone.isEmpty()) phone = safe(o, "mobileNumber");
        if (phone.isEmpty()) phone = safe(o, "phone");
        if (phone.isEmpty()) phone = safe(o, "contact");
        if (phone.isEmpty() || phone.equalsIgnoreCase("NA") || phone.equalsIgnoreCase("N/A") || phone.equals("-")) {
            android.widget.Toast.makeText(this, "No customer mobile number available", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String cleaned = phone.replaceAll("[^0-9+*#]", "");
        if (cleaned.isEmpty()) {
            android.widget.Toast.makeText(this, "Invalid customer mobile number", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent dial = new Intent(Intent.ACTION_DIAL);
            dial.setData(android.net.Uri.parse("tel:" + cleaned));
            startActivity(dial);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Phone app is not available", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void showDetails(JSONObject o) {
        // When returning from the tracking editor, keep the original screen
        // (dashboard/all-cases) as the destination for the next Back action.
        if (currentScreen != SCREEN_TRACKING) {
            previousScreen = currentScreen;
        }
        currentScreen = SCREEN_DETAILS;
        currentCase = o;
        hideKeyboard();
        root = vertical();
        root.setBackgroundColor(BG);
        root.setPadding(0, topInset, 0, bottomInset);

        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(10), dp(16), dp(10));
        bar.setBackground(rounded(NAVY, 0));
        TextView back = text("‹", 38, Color.WHITE, false);
        back.setGravity(Gravity.CENTER);
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(46)));
        LinearLayout title = vertical();
        title.addView(text("Customer Details", 19, Color.WHITE, true));
        gap(title, 2);
        title.addView(text("RepoTrack Case", 11.5f, Color.rgb(194, 211, 229), false));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);
        back.setOnClickListener(v -> goBackInApp());

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = vertical();
        body.setPadding(dp(12), dp(12), dp(12), dp(20));

        LinearLayout hero = card();
        hero.setBackground(rounded(NAVY, 20));
        hero.addView(text(safe(o, "customer").isEmpty() ? "Unknown Customer" : safe(o, "customer"), 23, Color.WHITE, true));
        gap(hero, 6);
        hero.addView(text("Loan A/C  " + safe(o, "loan"), 13, Color.rgb(207, 221, 237), false));
        gap(hero, 12);
        LinearLayout tags = horizontal();
        tags.addView(tag(safe(o, "portfolio"), Color.rgb(231, 246, 255), NAVY), new LinearLayout.LayoutParams(0, dp(34), 1));
        tags.addView(tag(safe(o, "bucket"), Color.rgb(232, 251, 244), Color.rgb(0, 117, 84)), new LinearLayout.LayoutParams(0, dp(34), 1));
        body.addView(hero);
        gap(body, 12);

        LinearLayout posCard = card();
        posCard.addView(text("Outstanding Principal (POS)", 12.5f, MUTED, false));
        gap(posCard, 5);
        posCard.addView(text(formatMoney(parseNum(o.optString("pos"))), 27, TEXT, true));
        gap(posCard, 4);
        posCard.addView(text("Product: " + safe(o, "product"), 12, MUTED, false));
        body.addView(posCard);
        gap(body, 12);

        section(body, "Complete Case Details", allCaseRows(o));
        gap(body, 10);

        LinearLayout callCard = card();
        callCard.addView(text("Contact History", 18, TEXT, true)); gap(callCard, 6);
        JSONArray calls = o.optJSONArray("callHistory");
        if (calls == null || calls.length() == 0) callCard.addView(text("No calls logged yet", 11.5f, MUTED, false));
        else { for(int i=Math.max(0,calls.length()-5);i<calls.length();i++) callCard.addView(text("📞 " + calls.optString(i), 12, TEXT, true)); }
        body.addView(callCard); gap(body, 10);

        LinearLayout shareCard = card();
        shareCard.addView(text("Quick Share", 18, TEXT, true));
        gap(shareCard, 5);
        shareCard.addView(text("Share this case in the compact RepoTrack format.", 11.5f, MUTED, false));
        gap(shareCard, 9);
        TextView share = text("SHARE CASE  ↗", 13, Color.WHITE, true);
        share.setGravity(Gravity.CENTER);
        share.setBackground(rounded(TEAL, 14));
        share.setPadding(0, dp(13), 0, dp(13));
        shareCard.addView(share);
        share.setOnClickListener(v -> shareCase(o));
        body.addView(shareCard);
        gap(body, 10);

        LinearLayout trackingCard = card();
        trackingCard.addView(text("Vehicle Tracking", 18, TEXT, true));
        gap(trackingCard, 6);
        trackingCard.addView(text("Use this to remember whether the vehicle is repossessed and where it is currently parked.", 11.5f, MUTED, false));
        gap(trackingCard, 10);
        TextView trackingStatus = text(trackingSummary(o), 13, trackingColor(o), true);
        trackingStatus.setPadding(dp(10), dp(9), dp(10), dp(9));
        trackingStatus.setBackground(rounded(trackingBackground(o), 12));
        trackingCard.addView(trackingStatus);
        body.addView(trackingCard);
        gap(body, 10);

        LinearLayout photosCard = card();
        photosCard.addView(text("Visit Photos", 18, TEXT, true));
        gap(photosCard, 5);
        photosCard.addView(text("Capture or select photos during a field visit.", 11.5f, MUTED, false));
        gap(photosCard, 9);
        TextView addPhoto = text("ADD VISIT PHOTO  📷", 13, Color.WHITE, true);
        addPhoto.setGravity(Gravity.CENTER);
        addPhoto.setBackground(rounded(TEAL, 14));
        addPhoto.setPadding(0, dp(13), 0, dp(13));
        photosCard.addView(addPhoto);
        addPhoto.setOnClickListener(v -> showPhotoChooser(o));
        addPhoto.setTag("visit_photo_add");
        LinearLayout thumbs = visitPhotoStrip(o);
        if (thumbs.getChildCount() > 0) { gap(photosCard, 10); photosCard.addView(thumbs); }
        body.addView(photosCard);
        gap(body, 10);

        LinearLayout actionCard = card();
        actionCard.addView(text("Field Actions", 18, TEXT, true)); gap(actionCard, 8);
        LinearLayout ar = horizontal();
        TextView callNow = actionButton("CALL CUSTOMER");
        TextView visitNow = actionButton("COMPLETE VISIT");
        TextView navNow = actionButton("NAVIGATE");
        ar.addView(callNow, weightedParams(true)); ar.addView(visitNow, weightedParams(false)); ar.addView(navNow, weightedParams(false)); actionCard.addView(ar);
        body.addView(actionCard);
        callNow.setOnClickListener(v -> { logCall(o); callCustomer(o); });
        visitNow.setOnClickListener(v -> showVisitReport(o));
        navNow.setOnClickListener(v -> navigateToCase(o));
        gap(body, 10);

        TextView edit = text("EDIT VEHICLE TRACKING", 13, Color.WHITE, true);
        edit.setGravity(Gravity.CENTER);
        edit.setBackground(rounded(TEAL, 14));
        edit.setPadding(0, dp(13), 0, dp(13));
        body.addView(edit);
        edit.setOnClickListener(v -> showTrackingEditor(o));

        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private String shareValue(JSONObject o, String key) {
        String value = safe(o, key).trim();
        if (value.isEmpty()) return "NA";
        return value.replace("-", " ").replace("\n", " ").trim();
    }

    private String buildShareText(JSONObject o) {
        // User-requested professional case-sharing format.
        String branch = safe(o, "branch");
        if (branch.isEmpty()) branch = "-";
        String modelMaker = safe(o, "modelName");
        if (modelMaker.isEmpty()) modelMaker = safe(o, "maker");
        if (modelMaker.isEmpty()) modelMaker = "-";
        return "Respected sir,\n" +
                "Loan No: " + shareValue(o, "loan") + "\n" +
                "Customer Name: " + shareValue(o, "customer") + "\n" +
                "Branch: " + branch.replace("\n", " ").trim() + "\n" +
                "Vehicle No: " + shareValue(o, "reg") + "\n" +
                "Model/Maker: " + modelMaker.replace("\n", " ").trim() + "\n" +
                "Chassis No: " + shareValue(o, "chassis") + "\n" +
                "Engine No: " + shareValue(o, "engine");
    }

    private void shareCase(JSONObject o) {
        String shareText = buildShareText(o);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "RepoTrack Case - " + shareValue(o, "loan"));
        send.putExtra(Intent.EXTRA_TEXT, shareText);
        startActivity(Intent.createChooser(send, "Share Case"));
    }

    private String[][] allCaseRows(JSONObject o) {
        java.util.Iterator<String> keys = o.keys();
        ArrayList<String[]> rows = new ArrayList<>();
        while (keys.hasNext()) {
            String key = keys.next();
            if (key.startsWith("_") || "visitPhotos".equals(key) || "callHistory".equals(key)) continue;
            String value = safe(o, key);
            if ("pos".equals(key)) value = formatMoney(parseNum(value));
            rows.add(new String[]{friendlyKey(key), value});
        }
        java.util.Collections.sort(rows, (a, b) -> {
            String[] preferred = {"customer","loan","loanAmount","pos","bucket","portfolio","product","reg","modelName","engine","chassis","mobile","address","status","repoDate","lastFollow","nextFollow","remarks","assignedTo","updatedBy","updatedAt"};
            int ai = preferredIndex(a[0]);
            int bi = preferredIndex(b[0]);
            return Integer.compare(ai, bi);
        });
        return rows.toArray(new String[0][0]);
    }

    private int preferredIndex(String label) {
        String[] order = {"Customer","Loan Account Number","Loan Amount","Outstanding Principal","Bucket","Bucket Status","Payment Status","Portfolio","Product","Registration Number","Model Name","Engine Number","Chassis Number","Mobile Number","Address","Status","Repossession Date","Last Follow-up","Next Follow-up","Remarks","Assigned To","Updated By","Updated At","Payment Status Source","Payment Status Updated At","Payment Status Updated By"};
        for (int i = 0; i < order.length; i++) if (order[i].equals(label)) return i;
        return 1000;
    }

    private String friendlyKey(String key) {
        if ("customer".equals(key)) return "Customer";
        if ("loan".equals(key)) return "Loan Account Number";
        if ("loanAmount".equals(key)) return "Loan Amount";
        if ("pos".equals(key)) return "Outstanding Principal";
        if ("bucket".equals(key)) return "Bucket";
        if ("bucketStatus".equals(key)) return "Bucket Status";
        if ("paymentStatus".equals(key)) return "Payment Status";
        if ("product".equals(key)) return "Product";
        if ("reg".equals(key)) return "Registration Number";
        if ("modelName".equals(key)) return "Model Name";
        if ("chassis".equals(key)) return "Chassis Number";
        if ("engine".equals(key)) return "Engine Number";
        if ("portfolio".equals(key)) return "Portfolio";
        if ("mobile".equals(key)) return "Mobile Number";
        if ("address".equals(key)) return "Address";
        if ("status".equals(key)) return "Status";
        if ("repoDate".equals(key)) return "Repossession Date";
        if ("lastFollow".equals(key)) return "Last Follow-up";
        if ("nextFollow".equals(key)) return "Next Follow-up";
        if ("remarks".equals(key)) return "Remarks";
        if ("assignedTo".equals(key)) return "Assigned To";
        if ("updatedBy".equals(key)) return "Updated By";
        if ("updatedAt".equals(key)) return "Updated At";
        if ("paymentStatusSource".equals(key)) return "Payment Status Source";
        if ("paymentStatusUpdatedAt".equals(key)) return "Payment Status Updated At";
        if ("paymentStatusUpdatedBy".equals(key)) return "Payment Status Updated By";
        return key;
    }

    private class AllCasesAdapter extends RecyclerView.Adapter<AllCasesAdapter.Holder> {
        private static final int PAGE_SIZE = 100;
        private final JSONArray source;
        private final ArrayList<Integer> matches = new ArrayList<>();
        private String query;
        private int visibleCount;
        private boolean loadingMore;
        private int queryGeneration = 0;

        AllCasesAdapter(JSONArray source, String query) {
            this.source = source == null ? new JSONArray() : source;
            this.query = query == null ? "" : query.toLowerCase(Locale.ROOT);
            rebuildNow();
        }

        void setQuery(String q) {
            final String next = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
            query = next;
            final int generation = ++queryGeneration;

            if (next.isEmpty()) {
                rebuildNow();
                notifyDataSetChanged();
                return;
            }

            searchExecutor.submit(() -> {
                ArrayList<Integer> result = new ArrayList<>();
                for (int i = 0; i < source.length(); i++) {
                    if (Thread.currentThread().isInterrupted()) return;
                    JSONObject o = source.optJSONObject(i);
                    if (o == null) continue;
                    String loan = safe(o, "loan").toLowerCase(Locale.ROOT);
                    String reg = safe(o, "reg").toLowerCase(Locale.ROOT);
                    String customer = safe(o, "customer").toLowerCase(Locale.ROOT);
                    String model = safe(o, "modelName").toLowerCase(Locale.ROOT);
                    if (loan.contains(next) || reg.contains(next)
                            || customer.contains(next) || model.contains(next)) {
                        result.add(i);
                    }
                }
                runOnUiThread(() -> {
                    if (generation != queryGeneration || !next.equals(query)) return;
                    matches.clear();
                    matches.addAll(result);
                    visibleCount = Math.min(PAGE_SIZE, matches.size());
                    loadingMore = false;
                    notifyDataSetChanged();
                });
            });
        }

        private void rebuildNow() {
            matches.clear();
            for (int i = 0; i < source.length(); i++) {
                JSONObject o = source.optJSONObject(i);
                if (o == null) continue;
                if (query.isEmpty() || safe(o, "loan").toLowerCase(Locale.ROOT).contains(query)
                        || safe(o, "reg").toLowerCase(Locale.ROOT).contains(query)
                        || safe(o, "customer").toLowerCase(Locale.ROOT).contains(query)
                        || safe(o, "modelName").toLowerCase(Locale.ROOT).contains(query)) {
                    matches.add(i);
                }
            }
            visibleCount = Math.min(PAGE_SIZE, matches.size());
            loadingMore = false;
        }

        void loadNextPage() {
            if (loadingMore || visibleCount >= matches.size()) return;
            loadingMore = true;
            int old = visibleCount;
            visibleCount = Math.min(visibleCount + PAGE_SIZE, matches.size());
            notifyItemRangeInserted(old, visibleCount - old);
            loadingMore = false;
        }

        int totalMatches() { return matches.size(); }

        // The row layout is built exactly once per recycled view (in onCreateViewHolder).
        // onBindViewHolder only updates text/tags/listeners on the existing views, instead
        // of tearing down and rebuilding the whole card on every scroll frame. This is the
        // single biggest win for smooth scrolling on large case lists.
        @Override
        public @androidx.annotation.NonNull Holder onCreateViewHolder(@androidx.annotation.NonNull ViewGroup parent, int viewType) {
            LinearLayout c = card();
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(10));
            c.setLayoutParams(lp);
            c.setBackground(bordered(CARD, BORDER, 16));
            c.setPadding(dp(14), dp(13), dp(14), dp(13));
            c.setElevation(dp(0.5f));

            LinearLayout top = horizontal();
            top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout names = vertical();
            TextView customerText = text("", 16, TEXT, true);
            TextView loanText = text("", 11.5f, MUTED, false);
            names.addView(customerText);
            gap(names, 3);
            names.addView(loanText);
            top.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            TextView bucket = tag("", Color.rgb(235, 244, 255), NAVY);
            top.addView(bucket, new LinearLayout.LayoutParams(dp(82), dp(30)));
            c.addView(top);
            gap(c, 8);
            TextView regText = text("", 12.5f, TEXT, true);
            c.addView(regText);
            gap(c, 4);
            TextView modelText = text("", 12.5f, TEXT, false);
            c.addView(modelText);
            gap(c, 4);
            TextView engineText = text("", 11.5f, MUTED, false);
            c.addView(engineText);
            gap(c, 10);
            TextView call = text("CALL CUSTOMER", 12, Color.WHITE, true);
            call.setGravity(Gravity.CENTER);
            call.setPadding(0, dp(10), 0, dp(10));
            call.setBackground(rounded(TEAL, 12));
            c.addView(call);
            gap(c, 8);
            TextView open = text("VIEW CASE DETAILS  →", 12, TEAL, true);
            open.setGravity(Gravity.END);
            c.addView(open);

            return new Holder(c, customerText, loanText, bucket, regText, modelText, engineText, call, open);
        }

        @Override public void onBindViewHolder(@androidx.annotation.NonNull Holder h, int position) {
            JSONObject o = source.optJSONObject(matches.get(position));
            if (o == null) return;
            h.customerText.setText(safe(o, "customer").isEmpty() ? "Unknown Customer" : safe(o, "customer"));
            h.loanText.setText("Loan A/C: " + safe(o, "loan"));
            h.bucket.setText(safe(o, "bucket").isEmpty() ? "—" : safe(o, "bucket"));
            h.regText.setText("Reg: " + safe(o, "reg"));
            h.modelText.setText("Model: " + (safe(o, "modelName").isEmpty() ? "—" : safe(o, "modelName")));
            h.engineText.setText("Engine: " + safe(o, "engine") + "   •   Chassis: " + safe(o, "chassis"));
            h.call.setOnClickListener(v -> callCustomer(o));
            h.card.setOnClickListener(v -> showDetails(o));
            h.open.setOnClickListener(v -> showDetails(o));
        }

        @Override public int getItemCount() { return visibleCount; }

        static class Holder extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final TextView customerText, loanText, bucket, regText, modelText, engineText, call, open;
            Holder(LinearLayout card, TextView customerText, TextView loanText, TextView bucket,
                   TextView regText, TextView modelText, TextView engineText, TextView call, TextView open) {
                super(card);
                this.card = card;
                this.customerText = customerText;
                this.loanText = loanText;
                this.bucket = bucket;
                this.regText = regText;
                this.modelText = modelText;
                this.engineText = engineText;
                this.call = call;
                this.open = open;
            }
        }
    }

    private String displayStatus(JSONObject o) {
        String s = safe(o, "status");
        if (s.isEmpty()) return "Not Repossessed";
        if (s.equalsIgnoreCase("YES") || s.equalsIgnoreCase("Repossessed")) return "Repossessed";
        if (s.equalsIgnoreCase("NO") || s.equalsIgnoreCase("Not Repossessed")) return "Not Repossessed";
        return s;
    }

    private String displayLocation(JSONObject o) {
        String s = safe(o, "location");
        return s.isEmpty() ? "Customer" : s;
    }

    private String trackingSummary(JSONObject o) {
        return "Repossession: " + displayStatus(o) + "  •  Location: " + displayLocation(o);
    }

    private int trackingColor(JSONObject o) {
        if (displayStatus(o).equalsIgnoreCase("Repossessed")) return Color.rgb(0, 117, 84);
        return Color.rgb(110, 90, 20);
    }

    private int trackingBackground(JSONObject o) {
        if (displayStatus(o).equalsIgnoreCase("Repossessed")) return Color.rgb(232, 251, 244);
        return Color.rgb(255, 248, 225);
    }

    private void showTrackingEditor(JSONObject o) {
        previousScreen = SCREEN_DETAILS;
        currentScreen = SCREEN_TRACKING;
        currentCase = o;
        hideKeyboard();
        root = vertical();
        root.setBackgroundColor(BG);
        root.setPadding(0, topInset, 0, bottomInset);

        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(10), dp(16), dp(10));
        bar.setBackground(rounded(NAVY, 0));
        TextView back = text("‹", 38, Color.WHITE, false);
        back.setGravity(Gravity.CENTER);
        bar.addView(back, new LinearLayout.LayoutParams(dp(44), dp(46)));
        LinearLayout title = vertical();
        title.addView(text("Edit Vehicle Tracking", 19, Color.WHITE, true));
        gap(title, 2);
        title.addView(text(safe(o, "reg").isEmpty() ? safe(o, "loan") : safe(o, "reg"), 11.5f, Color.rgb(194, 211, 229), false));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(bar);
        back.setOnClickListener(v -> goBackInApp());

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = vertical();
        body.setPadding(dp(12), dp(14), dp(12), dp(22));

        LinearLayout intro = card();
        intro.addView(text("Vehicle Tracking", 21, TEXT, true));
        gap(intro, 5);
        intro.addView(text("Only your repo/location tracking information is editable. Original loan and vehicle identifiers stay unchanged.", 12, MUTED, false));
        body.addView(intro);
        gap(body, 12);

        LinearLayout statusCard = card();
        statusCard.addView(text("Repossession Status", 18, TEXT, true));
        gap(statusCard, 5);
        statusCard.addView(text("Was this vehicle actually repossessed?", 12, MUTED, false));
        gap(statusCard, 8);
        RadioGroup statusGroup = new RadioGroup(this);
        statusGroup.setOrientation(RadioGroup.VERTICAL);
        RadioButton no = new RadioButton(this);
        no.setText("Not Repossessed");
        no.setTextSize(14);
        no.setTextColor(TEXT);
        no.setPadding(0, dp(5), 0, dp(5));
        RadioButton yes = new RadioButton(this);
        yes.setText("Repossessed");
        yes.setTextSize(14);
        yes.setTextColor(TEXT);
        yes.setPadding(0, dp(5), 0, dp(5));
        statusGroup.addView(no);
        statusGroup.addView(yes);
        statusCard.addView(statusGroup);
        if (displayStatus(o).equalsIgnoreCase("Repossessed")) yes.setChecked(true); else no.setChecked(true);
        body.addView(statusCard);
        gap(body, 12);

        LinearLayout locationCard = card();
        locationCard.addView(text("Current Vehicle Location", 18, TEXT, true));
        gap(locationCard, 5);
        locationCard.addView(text("Where is the vehicle physically parked right now?", 12, MUTED, false));
        gap(locationCard, 8);
        RadioGroup locationGroup = new RadioGroup(this);
        locationGroup.setOrientation(RadioGroup.VERTICAL);
        String[] locations = {"Customer", "My Parking", "Bank Yard", "Other"};
        RadioButton[] locationButtons = new RadioButton[locations.length];
        for (int i = 0; i < locations.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setText(locations[i]);
            rb.setTextSize(14);
            rb.setTextColor(TEXT);
            rb.setPadding(0, dp(5), 0, dp(5));
            locationButtons[i] = rb;
            locationGroup.addView(rb);
        }
        String currentLocation = displayLocation(o);
        int checkedIndex = 0;
        for (int i = 0; i < locations.length; i++) if (locations[i].equalsIgnoreCase(currentLocation)) checkedIndex = i;
        locationButtons[checkedIndex].setChecked(true);
        locationCard.addView(locationGroup);
        body.addView(locationCard);
        gap(body, 12);

        LinearLayout assignmentCard = card();
        assignmentCard.addView(text("Case Assignment", 18, TEXT, true));
        gap(assignmentCard, 5);
        assignmentCard.addView(text("Enter the team member's Firebase login email. They will see this case in My Cases.", 12, MUTED, false));
        gap(assignmentCard, 8);
        EditText assignedTo = editableField("Assigned user email (optional)", safe(o, "assignedTo"));
        assignedTo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        assignmentCard.addView(assignedTo);
        body.addView(assignmentCard);
        gap(body, 12);

        LinearLayout extraCard = card();
        extraCard.addView(text("Optional Details", 18, TEXT, true));
        gap(extraCard, 8);
        EditText repoDate = editableField("Repossession Date (optional)", safe(o, "repoDate"));
        EditText remarks = editableField("Remarks (optional)", safe(o, "remarks"));
        remarks.setMinLines(3);
        remarks.setGravity(Gravity.TOP | Gravity.START);
        extraCard.addView(repoDate);
        gap(extraCard, 9);
        extraCard.addView(remarks);
        body.addView(extraCard);
        gap(body, 14);

        LinearLayout visitCard = card();
        visitCard.addView(text("Visit Photos", 18, TEXT, true));
        gap(visitCard, 5);
        visitCard.addView(text("Add field-visit evidence for this case.", 11.5f, MUTED, false));
        gap(visitCard, 9);
        TextView visitPhoto = text("ADD VISIT PHOTO  📷", 13, Color.WHITE, true);
        visitPhoto.setGravity(Gravity.CENTER);
        visitPhoto.setBackground(rounded(TEAL, 14));
        visitPhoto.setPadding(0, dp(13), 0, dp(13));
        visitCard.addView(visitPhoto);
        visitPhoto.setOnClickListener(v -> showPhotoChooser(o));
        LinearLayout visitThumbs = visitPhotoStrip(o);
        if (visitThumbs.getChildCount() > 0) { gap(visitCard, 10); visitCard.addView(visitThumbs); }
        body.addView(visitCard);
        gap(body, 14);

        TextView save = text("SAVE VEHICLE STATUS", 14, Color.WHITE, true);
        save.setGravity(Gravity.CENTER);
        save.setBackground(rounded(TEAL, 14));
        save.setPadding(0, dp(14), 0, dp(14));
        body.addView(save);
        save.setOnClickListener(v -> {
            String status = yes.isChecked() ? "Repossessed" : "Not Repossessed";
            String location = locations[0];
            for (int i = 0; i < locationButtons.length; i++) if (locationButtons[i].isChecked()) location = locations[i];
            try {
                o.put("status", status);
                o.put("location", location);
                o.put("repoDate", repoDate.getText().toString().trim());
                o.put("remarks", remarks.getText().toString().trim());
                o.put("assignedTo", assignedTo.getText().toString().trim().toLowerCase(Locale.ROOT));
                o.put("updatedBy", currentUserEmail().isEmpty() ? "Guest" : currentUserEmail());
                o.put("updatedAt", new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new java.util.Date()));
                // Disk write happens off the UI thread so tapping SAVE never causes a stutter.
                ioExecutor.execute(() -> { try { store.save(data); } catch (Exception ignored) {} });
                if (cloudSync != null) cloudSync.upsertCase(o);
                Toast.makeText(this, "Vehicle status saved and synced", Toast.LENGTH_SHORT).show();
                showDetails(o);
            } catch (Exception e) {
                Toast.makeText(this, "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private void showPhotoChooser(JSONObject o) {
        photoCase = o;
        new AlertDialog.Builder(this)
                .setTitle("Visit Photo")
                .setItems(new String[]{"Take Photo", "Choose from Gallery"}, (dialog, which) -> {
                    if (which == 0) {
                        try {
                            Intent camera = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
                            if (camera.resolveActivity(getPackageManager()) != null) startActivityForResult(camera, REQUEST_VISIT_CAMERA);
                            else Toast.makeText(this, "Camera app is not available", Toast.LENGTH_SHORT).show();
                        } catch (Exception e) { Toast.makeText(this, "Unable to open camera", Toast.LENGTH_SHORT).show(); }
                    } else {
                        Intent gallery = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        gallery.setType("image/*");
                        gallery.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(gallery, REQUEST_VISIT_GALLERY);
                    }
                }).show();
    }

    private File visitPhotoDir() {
        File dir = new File(getFilesDir(), "visit_photos");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private JSONArray getVisitPhotos(JSONObject o) {
        JSONArray arr = o == null ? null : o.optJSONArray("visitPhotos");
        return arr == null ? new JSONArray() : arr;
    }

    private void addVisitPhotoFile(JSONObject o, File file) throws Exception {
        if (o == null || file == null || !file.exists()) return;
        JSONArray arr = getVisitPhotos(o);
        arr.put(file.getAbsolutePath());
        o.put("visitPhotos", arr);
        store.save(data);
        if (cloudSync != null) cloudSync.upsertCase(o);
    }

    private File saveBitmap(Bitmap bitmap) throws Exception {
        File file = new File(visitPhotoDir(), "visit_" + System.currentTimeMillis() + ".jpg");
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out);
        }
        return file;
    }

    private File copyPhotoUri(Uri uri) throws Exception {
        File file = new File(visitPhotoDir(), "visit_" + System.currentTimeMillis() + ".jpg");
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(file)) {
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n);
        }
        return file;
    }

    private LinearLayout visitPhotoStrip(JSONObject o) {
        LinearLayout row = horizontal();
        JSONArray arr = getVisitPhotos(o);
        int thumbPx = dp(86);
        for (int i = 0; i < arr.length(); i++) {
            String path = arr.optString(i, "");
            if (path.isEmpty()) continue;
            File f = new File(path);
            if (!f.exists()) continue;
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            // Full-resolution camera/gallery photos can be 10-50MB decoded as a bitmap.
            // Decoding a downsampled version sized for the thumbnail avoids OutOfMemory
            // crashes when a case has several visit photos on screen at once.
            Bitmap b = decodeSampledBitmap(path, thumbPx, thumbPx);
            if (b != null) image.setImageBitmap(b);
            image.setBackground(bordered(CARD, BORDER, 12));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(thumbPx, thumbPx);
            lp.setMargins(0, 0, dp(8), 0);
            row.addView(image, lp);
            final String photoPath = path;
            image.setOnClickListener(v -> showFullPhoto(photoPath));
        }
        return row;
    }

    private void showFullPhoto(String photoPath) {
        ImageView full = new ImageView(this);
        full.setScaleType(ImageView.ScaleType.FIT_CENTER);
        full.setAdjustViewBounds(true);
        int maxSide = Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        Bitmap b = decodeSampledBitmap(photoPath, maxSide, maxSide);
        if (b != null) full.setImageBitmap(b);
        new AlertDialog.Builder(this).setTitle("Visit Photo").setView(full).setPositiveButton("CLOSE", null).show();
    }

    /**
     * Decodes a bitmap downsampled to roughly fit reqWidth x reqHeight, instead of
     * loading the file at its native resolution. Prevents OutOfMemory crashes on
     * large camera/gallery photos.
     */
    private Bitmap decodeSampledBitmap(String path, int reqWidth, int reqHeight) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            int halfWidth = bounds.outWidth / 2;
            int halfHeight = bounds.outHeight / 2;
            while ((halfWidth / sample) >= reqWidth && (halfHeight / sample) >= reqHeight) {
                sample *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable e) {
            // Includes OutOfMemoryError: a bad thumbnail is better than a crash.
            return null;
        }
    }

    private EditText editableField(String hint, String value) {
        EditText e = new EditText(this);
        e.setSingleLine(false);
        e.setText(value);
        e.setHint(hint);
        e.setTextSize(14);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(bordered(Color.rgb(248, 250, 253), BORDER, 12));
        e.setMinHeight(dp(50));
        return e;
    }

    private TextView tag(String value, int bgColor, int textColor) {
        TextView t = text(value.isEmpty() ? "—" : value, 11.5f, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(bgColor, 18));
        return t;
    }

    private void section(LinearLayout parent, String title, String[][] rows) {
        LinearLayout c = card();
        c.addView(text(title, 18, TEXT, true));
        gap(c, 8);
        for (int i = 0; i < rows.length; i++) {
            LinearLayout row = horizontal();
            row.setPadding(0, dp(7), 0, dp(7));
            TextView label = text(rows[i][0], 11.5f, MUTED, false);
            TextView value = text(rows[i][1].isEmpty() ? "—" : rows[i][1], 12.5f, TEXT, true);
            value.setGravity(Gravity.END);
            value.setMaxLines(5);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 0.92f));
            row.addView(value, new LinearLayout.LayoutParams(0, -2, 1.08f));
            c.addView(row);
            if (i < rows.length - 1) {
                View line = new View(this);
                line.setBackgroundColor(BORDER);
                c.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
            }
        }
        parent.addView(c);
    }

    private String safe(JSONObject o, String key) {
        String s = o.optString(key, "");
        return s == null ? "" : s.trim();
    }

    private void hideKeyboard() {
        if (search != null) {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
    }

    private void pickExcel() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, 100);
    }

    private void exportExcel() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        i.putExtra(Intent.EXTRA_TITLE, "RepoTrack_Data.xlsx");
        startActivityForResult(i, 101);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent dataIntent) {
        super.onActivityResult(req, result, dataIntent);
        if (result != RESULT_OK || dataIntent == null) return;
        Uri u = dataIntent.getData();
        ioExecutor.execute(() -> {
            try {
                if (req == REQUEST_VISIT_CAMERA || req == REQUEST_VISIT_GALLERY) {
                    if (photoCase == null) return;
                    File saved;
                    if (req == REQUEST_VISIT_CAMERA) {
                        Object extra = dataIntent.getExtras() == null ? null : dataIntent.getExtras().get("data");
                        if (!(extra instanceof Bitmap)) throw new IOException("Camera did not return a photo");
                        saved = saveBitmap((Bitmap) extra);
                    } else {
                        saved = copyPhotoUri(dataIntent.getData());
                    }
                    addVisitPhotoFile(photoCase, saved);
                    runOnUiThread(() -> {
                        Toast.makeText(this, "Visit photo added", Toast.LENGTH_SHORT).show();
                        showDetails(photoCase);
                    });
                } else if (req == 100) {
                    File tmp = new File(getCacheDir(), "import.xlsx");
                    try (InputStream in = getContentResolver().openInputStream(u); FileOutputStream out = new FileOutputStream(tmp)) {
                        byte[] b = new byte[8192]; int n;
                        while ((n = in.read(b)) != -1) out.write(b, 0, n);
                    }
                    JSONArray imported = XlsxUtil.importXlsx(tmp);
                    mergeTrackingData(data, imported);
                    store.save(imported);
                    data = imported;
                    if (cloudSync != null) {
                        cloudSync.uploadAll(imported, new FirebaseSync.SimpleCallback() {
                            @Override public void ok() {}
                            @Override public void error(Exception e) {
                                runOnUiThread(() -> Toast.makeText(MainActivity.this,
                                        "Cloud upload failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
                            }
                        });
                    }
                    runOnUiThread(() -> { Toast.makeText(this, "Imported " + imported.length() + " cases", Toast.LENGTH_LONG).show(); showDashboard(); });
                } else if (req == 101) {
                    File tmp = new File(getCacheDir(), "export.xlsx");
                    XlsxUtil.exportXlsx(data, tmp);
                    try (InputStream in = new FileInputStream(tmp); OutputStream out = getContentResolver().openOutputStream(u)) {
                        byte[] b = new byte[8192]; int n;
                        while ((n = in.read(b)) != -1) out.write(b, 0, n);
                    }
                    runOnUiThread(() -> Toast.makeText(this, "Excel exported successfully", Toast.LENGTH_LONG).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Operation failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void mergeTrackingData(JSONArray oldData, JSONArray imported) {
        try {
            java.util.HashMap<String, JSONObject> byLoan = new java.util.HashMap<>();
            java.util.HashMap<String, JSONObject> byReg = new java.util.HashMap<>();
            for (int i = 0; i < oldData.length(); i++) {
                JSONObject old = oldData.getJSONObject(i);
                if (!safe(old, "loan").isEmpty()) byLoan.put(safe(old, "loan").toLowerCase(Locale.ROOT), old);
                if (!safe(old, "reg").isEmpty()) byReg.put(safe(old, "reg").toLowerCase(Locale.ROOT), old);
            }
            for (int i = 0; i < imported.length(); i++) {
                JSONObject fresh = imported.getJSONObject(i);
                JSONObject old = null;
                String loanKey = safe(fresh, "loan").toLowerCase(Locale.ROOT);
                String regKey = safe(fresh, "reg").toLowerCase(Locale.ROOT);
                if (!loanKey.isEmpty()) old = byLoan.get(loanKey);
                if (old == null && !regKey.isEmpty()) old = byReg.get(regKey);
                if (old == null) continue;
                String[] trackingKeys = {"status", "location", "repoDate", "lastFollow", "nextFollow", "remarks","assignedTo","updatedBy","updatedAt"};
                for (String key : trackingKeys) {
                    String value = safe(old, key);
                    if (!value.isEmpty()) fresh.put(key, value);
                }
            }
        } catch (Exception ignored) { }
    }

    private JSONArray filterBucket(JSONArray source, String name) { JSONArray out=new JSONArray(); for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null && normalizeBucket(safe(o,"bucket")).equals(name))out.put(o);} return out; }
    private JSONArray filterProduct(JSONArray source, String name) { JSONArray out=new JSONArray(); for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null && safe(o,"product").toUpperCase(Locale.ROOT).contains(name.toUpperCase(Locale.ROOT)))out.put(o);} return out; }
    private String normalizeBucket(String s){String u=s==null?"":s.trim().toUpperCase(Locale.ROOT);u=u.replace("BUCKET","").replace("BUCKET-","").trim(); if(u.equals("X"))return "X"; return u.replace(".0","");}
    private double sumPos(JSONArray source){double n=0;for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null)n+=parseNum(o.optString("pos"));}return n;}
    private JSONArray filterStatusContains(JSONArray source,String q){JSONArray out=new JSONArray();String needle=q==null?"":q.toLowerCase(Locale.ROOT);for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&safe(o,"status").toLowerCase(Locale.ROOT).contains(needle))out.put(o);}return out;}
    private JSONArray filterPendingFollowUps(JSONArray source){JSONArray out=new JSONArray();String today=new java.text.SimpleDateFormat("dd MMM yyyy",Locale.US).format(new java.util.Date());for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&!safe(o,"nextFollow").isEmpty()&&!safe(o,"nextFollow").contains(today))out.put(o);}return out;}
    private JSONArray filterRepossessed(JSONArray source){JSONArray out=new JSONArray();for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&displayStatus(o).equalsIgnoreCase("Repossessed"))out.put(o);}return out;}
    private JSONArray filterHighPriority(JSONArray source){JSONArray out=new JSONArray();for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&priorityScore(o)>=70)out.put(o);}return out;}
    private int countStatusContains(JSONArray source,String q){int n=0;for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&safe(o,"status").toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)))n++;}return n;}
    private int countPendingFollowUps(JSONArray source){int n=0;String today=new java.text.SimpleDateFormat("dd MMM yyyy",Locale.US).format(new java.util.Date());for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&!safe(o,"nextFollow").isEmpty()&&!safe(o,"nextFollow").contains(today))n++;}return n;}
    private int countRepossessed(JSONArray source){int n=0;for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&displayStatus(o).equalsIgnoreCase("Repossessed"))n++;}return n;}
    private int countHighPriority(JSONArray source){int n=0;for(int i=0;i<source.length();i++){JSONObject o=source.optJSONObject(i);if(o!=null&&priorityScore(o)>=70)n++;}return n;}
    private int priorityScore(JSONObject o){int score=25;String b=normalizeBucket(safe(o,"bucket"));if(b.equals("X"))score+=35;else if(b.equals("1"))score+=28;else if(b.equals("2"))score+=20;else if(b.equals("WOFF"))score+=12;double pos=parseNum(o.optString("pos"));if(pos>=500000)score+=20;else if(pos>=200000)score+=12;else if(pos>=50000)score+=7;String st=safe(o,"status").toLowerCase(Locale.ROOT);if(st.contains("not available")||st.contains("pending"))score+=8;if(st.contains("repossess"))score-=35;return Math.max(0,Math.min(100,score));}

    private int countBucket(String s) {
        int n = 0;
        try { for (int i = 0; i < data.length(); i++) if (normalizeBucket(data.getJSONObject(i).optString("bucket")).equalsIgnoreCase(normalizeBucket(s))) n++; } catch (Exception ignored) { }
        return n;
    }

    private int countProduct(String s) {
        int n = 0;
        try { for (int i = 0; i < data.length(); i++) if (data.getJSONObject(i).optString("product").equalsIgnoreCase(s)) n++; } catch (Exception ignored) { }
        return n;
    }

    private double sumPos() {
        double n = 0;
        try { for (int i = 0; i < data.length(); i++) n += parseNum(data.getJSONObject(i).optString("pos")); } catch (Exception ignored) { }
        return n;
    }

    private double parseNum(String s) {
        try { return Double.parseDouble(s.replace(",", "").replace("₹", "").trim()); } catch (Exception e) { return 0; }
    }

    private String formatInt(int n) { return NumberFormat.getIntegerInstance(Locale.US).format(n); }

    private String formatMoney(double n) {
        if (n >= 10000000) return "₹" + String.format(Locale.US, "%.2f", n / 10000000.0) + " Cr";
        if (n >= 100000) return "₹" + String.format(Locale.US, "%.2f", n / 100000.0) + " L";
        return "₹" + NumberFormat.getIntegerInstance(Locale.US).format(Math.round(n));
    }

    private String percent(int n, int total) {
        return total == 0 ? "0%" : String.format(Locale.US, "%.2f%%", (n * 100.0) / total);
    }
}
