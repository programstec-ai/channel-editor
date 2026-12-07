package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import com.programstec.channeleditor.android.AndroidChannelDb;
import com.programstec.channeleditor.android.AndroidHttp;
import com.programstec.channeleditor.android.FileSession;
import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.NameField;
import com.programstec.channeleditor.core.SatPos;
import com.programstec.channeleditor.android.OnlineTranslate;
import com.programstec.channeleditor.core.ArabicDict;
import com.programstec.channeleditor.core.Arabize;
import com.programstec.channeleditor.core.ArabicWords;
import com.programstec.channeleditor.core.DvbText;
import com.programstec.channeleditor.core.SaveName;
import com.programstec.channeleditor.core.Bidi;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Lang;
import com.programstec.channeleditor.core.MoveResult;
import com.programstec.channeleditor.core.NameSearch;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;
import com.programstec.channeleditor.core.ViewMode;
import com.programstec.channeleditor.core.tp.FileTpSource;
import com.programstec.channeleditor.core.tp.MemoryTpCache;
import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.OurTpSource;
import com.programstec.channeleditor.core.tp.SiteTpSource;
import com.programstec.channeleditor.core.tp.TpCache;
import com.programstec.channeleditor.core.tp.TpCount;
import com.programstec.channeleditor.core.tp.TpEntry;
import com.programstec.channeleditor.core.tp.TpList;
import com.programstec.channeleditor.core.tp.TpPos;
import com.programstec.channeleditor.core.tp.TpResult;
import com.programstec.channeleditor.core.tp.TpSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;

public class ChannelsActivity extends Activity {

    /** Between a channel's name and its state words: a comma, so the row reads as one line. */
    private static final String SEP = "\u060C ";

    private static final int REQ_ARABIZE = 9001;
    private static final int REQ_SAT_MANAGE = 91;
    private static final int REQ_FILE_MENU = 92;
    private static final int REQ_SETTINGS = 93;
    private static final int REQ_TP_MANAGE = 94;
    private static final int REQ_PICK_SATS = 95;
    private static final int REQ_DUPLICATES = 96;
    private static final int REQ_ACTIONS = 97;
    private String settingsLang;
    private boolean datedSave;

    private static final int REQ_OPEN = 21;
    private static final int REQ_SAVE_AS = 22;
    private static final int REQ_IMPORT = 23;
    private static final int REQ_SAVE_LIST = 24;
    private static final int MAX_IMPORT = 2 * 1024 * 1024;
    private static final long DOUBLE_MS = 400;
    /** Time for a closing dialog to leave the screen before the result is announced. */
    private static final long ANNOUNCE_MS = 250;

    private final ChannelStore store = new ChannelStore();
    private ChannelDb db;
    private FileSession session;
    private final ViewMode mode = new ViewMode();
    private String shownLang;

    private final List<Channel> staged = new ArrayList<Channel>();
    private List<Channel> mainView = new ArrayList<Channel>();
    private List<Channel> stagedView = new ArrayList<Channel>();
    private boolean tabMoved = false;
    private boolean pendingWrite = false;
    /** True while a save is running off the main thread. */
    private boolean saving = false;
    /** Set by the opening thread once the file is in memory, so the screen may read it. */
    private volatile boolean openReady = false;

    private ChannelAdapter adapter;
    private ChannelListView list;
    private Button btnView, btnSat, btnTp, tabList, tabMovedBtn;
    private TextView status;

    private long lastClickId = -1;
    private long lastClickAt = 0;
    /** The digits he has typed on the list, held for a moment so 1 then 2 then 2 is 122. */
    private static final long DIGIT_HOLD_MS = 1200;
    private final StringBuilder typedDigits = new StringBuilder();
    private final Handler digitHandler = new Handler();
    private final Runnable digitReset = new Runnable() {
        public void run() { typedDigits.setLength(0); }
    };
    /** The name he is searching for, empty when the whole view is shown. */
    private String searchQuery = "";
    private Button btnSearch;
    private Button btnChanAction;
    private static final int CHAN_ACT_MOVE = 0;
    private static final int CHAN_ACT_DELETE = 1;
    private static final int CHAN_ACT_RENAME = 2;
    private static final int CHAN_ACT_FAV = 3;
    private static final int CHAN_ACT_LOCK = 4;
    private static final int CHAN_ACT_SKIP = 5;
    private static final int CHAN_ACT_SWAP = 6;
    private int chanAction = CHAN_ACT_MOVE;

    /** The list held in the app for this session; nothing of it is written to disk unless he saves it. */
    private final TpCache tpCache = new MemoryTpCache();
    private final AndroidHttp http = new AndroidHttp();
    private TpList heldList;
    private byte[] heldRaw;
    private boolean mergeFromImport;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_channels);
        Titles.set(this, R.string.app_title_full);

        status = (TextView) findViewById(R.id.status);
        list = (ChannelListView) findViewById(R.id.list);
        btnView = null;   // the view label lives in the actions screen now
        btnSat = (Button) findViewById(R.id.btnSat);
        btnTp = (Button) findViewById(R.id.btnTp);
        tabList = (Button) findViewById(R.id.tabList);
        tabMovedBtn = (Button) findViewById(R.id.tabMoved);

        adapter = new ChannelAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View v, int position, long id) {
                onChannelPressed(position);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View v, int position, long id) {
                Channel c = adapter.getItem(position);
                if (c != null) openChannelMenu(c);
                return true;
            }
        });
        SwipeTabs swipe = new SwipeTabs(this, new SwipeTabs.Listener() {
            public void onSwipe(boolean toTheRight) {
                setTab(toTheRight);
            }
        });
        View rootView = findViewById(R.id.root);
        if (rootView != null) rootView.setOnTouchListener(swipe);
        list.setOnTouchListener(swipe);

        list.setOnKeyHoldListener(new ChannelListView.OnKeyHoldListener() {
            public void onKeyHold(int position) {
                Channel c = adapter.getItem(position);
                if (c != null) openChannelMenu(c);
            }
        });

        btnSat.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { chooseSatellite(); }
        });
        btnTp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { chooseTransponder(); }
        });
        tabList.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setTab(false); }
        });
        tabMovedBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setTab(true); }
        });

        // One button now: everything below used to be six rows of buttons under the list.
        findViewById(R.id.btnMenu).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openActions(); }
        });

        // The five sections sit in the bar at the bottom, the way True Fit holds its tabs.
        // The channels tab is the screen itself, so it stays selected and does nothing.
        View secChannels = findViewById(R.id.tabSecChannels);
        if (secChannels != null) secChannels.setSelected(true);
        findViewById(R.id.tabSecSat).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startSatManage(); }
        });
        findViewById(R.id.tabSecFav).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showFavourites(); }
        });
        findViewById(R.id.tabSecFile).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFileMenu(); }
        });
        findViewById(R.id.tabSecSettings).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSettings(); }
        });


        final Uri uri = getIntent() == null ? null : getIntent().getData();
        if (uri == null) {
            finish();
            return;
        }
        openInBackground(uri, savedInstanceState);
    }

    /**
     * Opens the file off the main thread. A big file takes long enough that the screen
     * would sit still and silent, so he hears that it started, then the same line he
     * always hears once the list is built.
     */
    private void openInBackground(final Uri uri, final Bundle savedInstanceState) {
        announce(getString(R.string.open_started));
        new Thread(new Runnable() {
            public void run() {
                FileSession opened = null;
                ChannelDb openedDb = null;
                Throwable failure = null;
                final String cachePath = uri != null && "file".equals(uri.getScheme()) ? uri.getPath() : null;
                long cacheMod = 0;
                long cacheLen = 0;
                if (cachePath != null) {
                    java.io.File f = new java.io.File(cachePath);
                    cacheMod = f.lastModified();
                    cacheLen = f.length();
                }
                try {
                    if (cachePath != null && SessionCache.matches(cachePath, cacheMod, cacheLen)) {
                        // The same file, unchanged on disk: use what is already in memory.
                        opened = SessionCache.session();
                        openedDb = SessionCache.db();
                    } else {
                        opened = FileSession.open(ChannelsActivity.this, uri);
                        openedDb = opened.openDb();
                        if (cachePath != null) SessionCache.put(cachePath, cacheMod, cacheLen, opened, openedDb);
                    }
                    store.load(openedDb);
                    store.nameField = opened.nameField();
                    openReady = true;
                } catch (Throwable t) {
                    failure = t;
                }
                final FileSession fs = opened;
                final ChannelDb fdb = openedDb;
                final Throwable fe = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing() || isDestroyed()) {
                            if (fdb != null) { try { fdb.close(); } catch (Throwable ignored) { } }
                            return;
                        }
                        if (fe != null) { showOpenFailed(fe); return; }
                        // Reading this volatile field is what makes everything the opening
                        // thread wrote visible on this one.
                        if (!openReady) return;
                        session = fs;
                        db = fdb;
                        afterOpen(uri, savedInstanceState);
                    }
                });
            }
        }).start();
    }

    /** The same box he has always seen when a file cannot be opened. */
    private void showOpenFailed(Throwable t) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.app_title_full)
                .setMessage(t instanceof FileSession.FlashImageException
                        ? R.string.flash_refused : R.string.open_failed)
                .setPositiveButton(R.string.close, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { finish(); }
                })
                .show();
    }

    /** The screen itself, once the file is in memory. */
    private void afterOpen(Uri uri, Bundle savedInstanceState) {
        if (mode.satId < 0 && !store.satellites().isEmpty()) mode.satId = pickDefaultSatellite();
        mode.satScope = resolveScope(uri.toString());
        Sections.uri = uri;
        shownLang = Sections.lookKey(this);
        // The gate: when the file holds channels on more than one satellite he says which one
        // he works on before any channel is listed, so a list mixing every satellite never
        // appears first and he is never in doubt about the satellite he is editing.
        // Only on a fresh open: a recreate (a language change, for one) keeps the satellite
        // he already confirmed instead of asking him again.
        if (savedInstanceState == null && needsSatGate()) { showSatGate(); return; }
        applyView();
        String opened;
        if (session.kind == FileSession.KIND_HB8) {
            opened = getString(R.string.opened_hb8);
        } else if (session.kind == FileSession.KIND_XML) {
            opened = getString(R.string.opened_xml);
        } else if (session.kind == FileSession.KIND_SQLBOX) {
            opened = getString(R.string.opened_sqlbox);
        } else if (session.kind == FileSession.KIND_NGZ) {
            opened = getString(R.string.opened_ngz);
        } else if (session.kind == FileSession.KIND_CHL) {
            opened = getString(R.string.opened_chl);
        } else {
            opened = getString(R.string.opened_nsvc);
        }
        // The count he hears is the count of the screen he lands on, never the whole receiver.
        // Said after a wait, so the reader has finished the row it is reading and the whole
        // sentence is heard instead of the start of it.
        Speak.after(status, opened + " " + scopeLine() + ". "
                + getString(R.string.count_channels, Fmt.n(mainView.size())));
        // A row tapped in the files screen asks for the satellite page straight away.
        handlePanel(getIntent() == null ? Sections.SEC_NONE
                : getIntent().getIntExtra(Sections.EXTRA_PANEL, Sections.SEC_NONE));
    }

    /** Another screen sent him here for one of the sections. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent == null) return;
        setIntent(intent);
        handlePanel(intent.getIntExtra(Sections.EXTRA_PANEL, Sections.SEC_NONE));
    }

    private void handlePanel(int panel) {
        if (panel == Sections.SEC_FILE) openFileMenu();
        else if (panel == Sections.SEC_FAV) showFavourites();
        else if (panel == Sections.SEC_SAT) startSatManage();
    }

    /** The satellite page can be left through the bar, so the list catches up here too. */
    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLook(this, shownLang)) { recreate(); return; }
        if (SatSession.changed) {
            SatSession.changed = false;
            applySatChanges();
        }
    }


    private int pickDefaultSatellite() {
        List<Satellite> sats = store.satellites();
        int best = sats.get(0).id;
        int bestCount = -1;
        for (Satellite s : sats) {
            int n = 0;
            for (Channel c : store.all(ChannelStore.TV)) if (c.satId == s.id) n++;
            if (n > bestCount) { bestCount = n; best = s.id; }
        }
        return best;
    }

    // ---------------------------------------------------------------- view

    private void applyView() {
        // The numbers on the rows follow the filter: filtered to a satellite, each satellite
        // numbers its own channels from one. Nothing here reaches the file.
        boolean movedSatellite = false;
        if (mode.needsSat() && mode.satId < 0 && !store.satellites().isEmpty()) {
            // The satellite he was working on is gone: land on one that holds channels,
            // never on a satellite with an empty list, and say which one it is.
            mode.satId = pickDefaultSatellite();
            movedSatellite = true;
        }
        if (mode.needsTp() && mode.tpId < 0) {
            List<Transponder> tps = store.transpondersOf(mode.satId);
            if (!tps.isEmpty()) mode.tpId = tps.get(0).id;
        }
        List<Channel> full = store.view(mode);
        mainView = new ArrayList<Channel>(full.size());
        for (Channel c : full) if (!staged.contains(c) && NameSearch.matches(c.name, searchQuery)) mainView.add(c);
        stagedView = new ArrayList<Channel>();
        for (Channel c : staged) if (c.type == mode.type() && NameSearch.matches(c.name, searchQuery)) stagedView.add(c);
        // A filter counts its own rows from one, and restarts at every satellite in the view;
        // with nothing filtered the numbers are the file's own.
        // A search can leave rows of many satellites in one view, so that view counts as one
        // run: restarting at every satellite would print the same number on more than one row,
        // and a typed number could no longer say which row he read it on.
        boolean restartPerSat = isFiltered() && searchQuery.length() == 0
                && !mode.onlyTest && !mode.onlyBroken;
        store.setRowNumbers(mainView, restartPerSat);
        typedDigits.setLength(0);
        digitHandler.removeCallbacks(digitReset);
        updateComboLabels();
        updateSelectAllButton();
        updateSearchButton();
        adapter.notifyDataSetChanged();
        int count = tabMoved ? stagedView.size() : mainView.size();
        int selected = stagedInScope().size();
        // «المحدد: 3 من 8244»: the marked ones against every channel in the file.
        status.setText(getString(R.string.count_channels, Fmt.n(count)) + " · "
                + getString(R.string.sel_status, Fmt.n(selected), Fmt.n(store.size())));
        lastClickId = -1;
        if (movedSatellite) {
            announce(getString(R.string.sat_fallback, scopeName(), Fmt.n(count)));
        }
        View listTab = findViewById(R.id.tabList);
        View movedTab = findViewById(R.id.tabMoved);
        if (listTab != null) listTab.setSelected(!tabMoved);
        if (movedTab != null) movedTab.setSelected(tabMoved);
    }

    /** True when everything shown is marked, so the actions screen says «إلغاء التحديد». */
    private boolean allShownSelected() {
        List<Channel> view = tabMoved ? stagedView : mainView;
        if (view.isEmpty()) return !stagedInScope().isEmpty();
        for (Channel c : view) if (!c.selected) return false;
        return true;
    }

    private void runAction(int action) {
        switch (action) {
            case ActionsActivity.A_VIEW: chooseView(); break;
            case ActionsActivity.A_CHAN_ACTION: chooseChanAction(); break;
            case ActionsActivity.A_RUN: runChanAction(); break;
            case ActionsActivity.A_SEARCH: onSearchButton(); break;
            case ActionsActivity.A_SEARCH_NUM: showNumberSearchDialog(); break;
            case ActionsActivity.A_ARABIZE: startArabize(); break;
            case ActionsActivity.A_SCAN: scanEncrypted(); break;
            case ActionsActivity.A_SELECT_ALL: toggleSelectAll(); break;
            case ActionsActivity.A_DUPLICATES: openDuplicates(); break;
            case ActionsActivity.A_UNDO: undoLast(); break;
        }
    }

    private void openActions() {
        Intent i = new Intent(this, ActionsActivity.class);
        i.putExtra(ActionsActivity.EXTRA_VIEW_LABEL, getString(R.string.view_label, getString(viewNameRes(mode.mode))));
        i.putExtra(ActionsActivity.EXTRA_SEARCH_LABEL, getString(searchQuery.length() > 0 ? R.string.search_clear : R.string.btn_search));
        i.putExtra(ActionsActivity.EXTRA_SELECT_LABEL, getString(allShownSelected() ? R.string.sel_none : R.string.sel_all));
        i.putExtra(ActionsActivity.EXTRA_CAN_UNDO, store.canUndo());
        startActivityForResult(i, REQ_ACTIONS);
    }

    private void updateComboLabels() {
        if (btnView != null) btnView.setText(getString(R.string.view_label, getString(viewNameRes(mode.mode))));
        btnSat.setVisibility(store.satellites().isEmpty() ? View.GONE : View.VISIBLE);
        String pos = scopePos();
        btnSat.setText((CharSequence) (pos.length() == 0
                ? getString(R.string.sat_btn_plain, scopeName())
                : getString(R.string.sat_btn_pos, scopeName(), pos)));
        if (mode.needsTp()) {
            btnTp.setVisibility(View.VISIBLE);
            String label = getString(R.string.choose_tp);
            for (Transponder t : store.transponders()) {
                if (t.id == mode.tpId) { label = t.label(); break; }
            }
            btnTp.setText(getString(R.string.tp_label, label));
        } else {
            btnTp.setVisibility(View.GONE);
        }
    }

    private int viewNameRes(int m) {
        switch (m) {
            case ViewMode.RADIO_ALL: return R.string.view_radio_all;
            case ViewMode.TV_FREE: return R.string.view_tv_free;
            case ViewMode.TV_ENC: return R.string.view_tv_enc;
            case ViewMode.RADIO_FREE: return R.string.view_radio_free;
            case ViewMode.RADIO_ENC: return R.string.view_radio_enc;
            case ViewMode.SAT_TV: return R.string.view_sat_tv;
            case ViewMode.SAT_RADIO: return R.string.view_sat_radio;
            case ViewMode.TP_TV: return R.string.view_tp_tv;
            case ViewMode.TP_RADIO: return R.string.view_tp_radio;
            default: return R.string.view_tv_all;
        }
    }

    private void chooseView() {
        final String[] names = new String[12];
        for (int i = 0; i < 10; i++) names[i] = getString(viewNameRes(i));
        names[10] = getString(R.string.filter_test);
        names[11] = getString(R.string.filter_broken);
        int checked = mode.onlyBroken ? 11 : (mode.onlyTest ? 10 : mode.mode);
        new AlertDialog.Builder(this)
                .setTitle(R.string.choose_view)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        mode.onlyTest = which == 10;
                        mode.onlyBroken = which == 11;
                        if (which >= 10) {
                            mode.mode = ViewMode.TV_ALL;
                            d.dismiss();
                            applyView();
                            announce(names[which] + ". " + getString(R.string.count_channels, Fmt.n(mainView.size())));
                            list.requestFocus();
                            return;
                        }
                        mode.mode = which;
                        if (mode.needsSat() && mode.satId < 0 && !store.satellites().isEmpty()) {
                            mode.satId = store.satellites().get(0).id;
                        }
                        if (mode.needsTp()) {
                            List<Transponder> tps = store.transpondersOf(mode.satId);
                            mode.tpId = tps.isEmpty() ? -1 : tps.get(0).id;
                        }
                        d.dismiss();
                        applyView();
                        announce(names[which] + ". " + getString(R.string.count_channels, Fmt.n(mainView.size())));
                        list.requestFocus();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** «نايل سات، سبع درجات غرب», the satellite the screen is working inside. */
    private String scopeLine() {
        String pos = scopePos();
        return pos.length() == 0
                ? getString(R.string.sat_btn_plain, scopeName())
                : getString(R.string.sat_btn_pos, scopeName(), pos);
    }

    /** The satellite every command works inside, or all of them. */
    private String scopeName() {
        if (mode.satScope < 0) return getString(R.string.all_satellites);
        Satellite s = store.satellite(mode.satScope);
        return s == null ? getString(R.string.all_satellites) : s.name;
    }

    /** The chosen satellite's position, or "" when it is all of them or the file stores none. */
    private String scopePos() {
        if (mode.satScope < 0) return "";
        return posText(store.satellite(mode.satScope));
    }

    /** «سبع درجات غرب» in Arabic, «7.0° W» in the other two languages. */
    private String posText(Satellite s) {
        if (s == null || !s.hasPosition()) return "";
        if (Lang.AR.equals(LocaleHelper.getLang(this))) return SatPos.arabic(s.posTenths);
        return SatPos.numeric(s.posTenths, getString(R.string.sat_east), getString(R.string.sat_west));
    }

    /** One row of the satellite list: the name as stored, its position, then its number. */
    private String rowText(Satellite s, int number) {
        String pos = posText(s);
        return pos.length() == 0
                ? getString(R.string.sat_row_plain, Bidi.name(s.name), Fmt.n(number))
                : getString(R.string.sat_row_pos, Bidi.name(s.name), pos, Fmt.n(number));
    }

    private int countOf(int satId) {
        int n = 0;
        for (Channel c : store.all(mode.type())) if (c.satId == satId) n++;
        return n;
    }

    // ------------------------------------------------------------ the satellite gate

    /** True when more than one satellite holds channels, so he has something to choose. */
    private boolean needsSatGate() {
        int n = 0;
        for (Satellite s : store.satellites()) if (channelsIn(s.id) > 0) n++;
        return n > 1;
    }

    private int channelsIn(int satId) {
        return tvIn(satId) + radioIn(satId);
    }

    private int tvIn(int satId) {
        int n = 0;
        for (Channel c : store.all(ChannelStore.TV)) if (c.satId == satId) n++;
        return n;
    }

    private int radioIn(int satId) {
        int n = 0;
        for (Channel c : store.all(ChannelStore.RADIO)) if (c.satId == satId) n++;
        return n;
    }

    /**
     * One row of the gate: the name as the file writes it (it carries the receiver's own
     * satellite number), its position, then what it holds. No second number: the file's
     * own satellite number and the row's place in this list are two different numbers, and
     * saying either beside the one already in the name would mislead him.
     */
    private String gateRow(Satellite s) {
        String pos = posText(s);
        int tv = tvIn(s.id), radio = radioIn(s.id);
        if (pos.length() == 0) {
            return radio == 0
                    ? getString(R.string.sat_gate_plain_tv, s.name, Fmt.n(tv))
                    : getString(R.string.sat_gate_plain, s.name, Fmt.n(tv), Fmt.n(radio));
        }
        return radio == 0
                ? getString(R.string.sat_gate_row_tv, s.name, pos, Fmt.n(tv))
                : getString(R.string.sat_gate_row, s.name, pos, Fmt.n(tv), Fmt.n(radio));
    }

    /**
     * The gate itself: the satellites that hold channels, the one he worked on last already
     * chosen, the count beside each name, and one button that confirms. Nothing is listed
     * behind it; cancelling closes the file and goes back to the first screen.
     */
    private void showSatGate() {
        final List<Satellite> sats = new ArrayList<Satellite>();
        for (Satellite s : store.satellites()) if (channelsIn(s.id) > 0) sats.add(s);
        Collections.sort(sats, new Comparator<Satellite>() {
            public int compare(Satellite a, Satellite b) {
                int na = channelsIn(a.id), nb = channelsIn(b.id);
                if (na != nb) return nb - na;
                return a.sortNum - b.sortNum;
            }
        });
        final String[] rows = new String[sats.size() + 1];
        // The dropdown opens on the satellite this file already starts on, which is the one
        // he picked for it before, or Nilesat, or the one holding the most channels.
        int chosen = 0;
        for (int i = 0; i < sats.size(); i++) {
            Satellite s = sats.get(i);
            rows[i] = gateRow(s);
            if (s.id == mode.satScope) chosen = i;
        }
        rows[sats.size()] = getString(R.string.sat_gate_all, Fmt.n(store.size()));
        if (mode.satScope < 0) chosen = sats.size();
        // The list he picks from is a dropdown in the box, not a sentence he has to trust:
        // he opens it, hears the satellites with their counts, chooses, then presses تنفيذ.
        SatPick.show(this, R.string.choose_sat, getString(R.string.sat_gate_hint, Fmt.n(sats.size())),
                rows, chosen, new SatPick.OnPick() {
                    public void picked(int which) {
                        if (which < 0) which = 0;
                        mode.satScope = which >= sats.size() ? -1 : sats.get(which).id;
                        // A satellite means that satellite's channels and nothing else, so
                        // every other filter is dropped here as it is when he picks one from
                        // the screen itself.
                        mode.mode = ViewMode.TV_ALL;
                        mode.onlyTest = false;
                        mode.onlyBroken = false;
                        if (mode.satScope >= 0) mode.satId = mode.satScope;
                        rememberScope();
                        afterGate();
                    }
                }, new Runnable() {
                    public void run() { finish(); }
                });
    }

    /** After the gate: the channel list, then one line naming the satellite and its count. */
    private void afterGate() {
        applyView();
        startAtFirstChannel();
        Speak.after(status, getString(R.string.sat_gate_done, Bidi.name(scopeName()),
                Fmt.n(mainView.size())));
        handlePanel(getIntent() == null ? Sections.SEC_NONE
                : getIntent().getIntExtra(Sections.EXTRA_PANEL, Sections.SEC_NONE));
        list.requestFocus();
    }

    /** Nilesat at 7.0 west, else a name that says Nilesat, else the satellite with most channels. */
    private int resolveScope(String uriKey) {
        android.content.SharedPreferences p = getSharedPreferences(LocaleHelper.PREFS, MODE_PRIVATE);
        String key = "sat_scope:" + uriKey;
        if (p.contains(key)) {
            int saved = p.getInt(key, -1);
            if (saved == -2) return -1;
            if (store.satellite(saved) != null && countOf(saved) > 0) return saved;
        }
        List<Satellite> sats = store.satellites();
        if (sats.isEmpty()) return -1;
        for (Satellite s : sats) if (isNilesat(s) && countOf(s.id) > 0) return s.id;
        int best = -1, bestCount = -1;
        for (Satellite s : sats) {
            int n = countOf(s.id);
            if (n > bestCount) { bestCount = n; best = s.id; }
        }
        return bestCount > 0 ? best : -1;
    }

    private static boolean isNilesat(Satellite s) {
        if (s.posTenths == -70) return true;
        String n = s.name == null ? "" : s.name.toLowerCase(java.util.Locale.US);
        return n.contains("nile") || s.name.contains("نايل") || s.name.contains("نيل");
    }

    private void rememberScope() {
        String uri = session == null ? "" : session.uri.toString();
        getSharedPreferences(LocaleHelper.PREFS, MODE_PRIVATE).edit()
                .putInt("sat_scope:" + uri, mode.satScope < 0 ? -2 : mode.satScope).apply();
    }

    private void chooseSatellite() {
        // The tree lists the satellites that hold channels. A satellite with none is not
        // gone: the full set stays on the transponders page, where he can still reach it.
        final List<Satellite> sats = new ArrayList<Satellite>();
        for (Satellite s : store.satellites()) if (channelsIn(s.id) > 0) sats.add(s);
        if (sats.isEmpty()) { announce(getString(R.string.no_satellites)); return; }
        // count once per satellite, then order biggest first so the satellite he uses most is at the top
        final Map<Integer, Integer> counts = new HashMap<Integer, Integer>();
        for (Channel c : store.all(mode.type())) {
            Integer was = counts.get(c.satId);
            counts.put(c.satId, was == null ? 1 : was + 1);
        }
        Collections.sort(sats, new Comparator<Satellite>() {
            public int compare(Satellite a, Satellite b) {
                Integer ca = counts.get(a.id), cb = counts.get(b.id);
                int na = ca == null ? 0 : ca, nb = cb == null ? 0 : cb;
                if (na != nb) return nb - na;
                return a.sortNum - b.sortNum;
            }
        });
        final String[] names = new String[sats.size() + 1];
        int chosen = 0;
        for (int i = 0; i < sats.size(); i++) {
            Satellite s = sats.get(i);
            names[i] = rowText(s, i + 1);
            if (s.id == mode.satScope) chosen = i;
        }
        names[sats.size()] = getString(R.string.sat_row_plain,
                getString(R.string.all_satellites), Fmt.n(sats.size() + 1));
        if (mode.satScope < 0) chosen = sats.size();
        // The same box as the gate: a dropdown of the satellites, then تنفيذ.
        SatPick.show(this, R.string.choose_sat, null, names, chosen, new SatPick.OnPick() {
            public void picked(int which) {
                if (which < 0) which = 0;
                mode.satScope = which >= sats.size() ? -1 : sats.get(which).id;
                // A satellite means that satellite's channels: free and encrypted,
                // and nothing else, so every other filter is dropped here.
                mode.mode = ViewMode.TV_ALL;
                mode.onlyTest = false;
                mode.onlyBroken = false;
                if (mode.satScope >= 0) {
                    mode.satId = mode.satScope;
                    if (mode.needsTp()) {
                        List<Transponder> tps = store.transpondersOf(mode.satId);
                        mode.tpId = tps.isEmpty() ? -1 : tps.get(0).id;
                    }
                }
                rememberScope();
                applyView();
                // A new satellite begins at its own first channel, not at the row the
                // previous satellite's list had reached.
                startAtFirstChannel();
                announce(scopeLine() + ". "
                        + getString(R.string.count_channels, Fmt.n(mainView.size())));
                list.requestFocus();
            }
        }, null);
    }

    private void chooseTransponder() {
        final List<Transponder> tps = store.transpondersOf(mode.satId);
        if (tps.isEmpty()) { announce(getString(R.string.no_transponders)); return; }
        String[] names = new String[tps.size()];
        int checked = -1;
        for (int i = 0; i < tps.size(); i++) {
            names[i] = tps.get(i).label();
            if (tps.get(i).id == mode.tpId) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.choose_tp)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        mode.tpId = tps.get(which).id;
                        d.dismiss();
                        applyView();
                        announce(names[which] + ". " + getString(R.string.count_channels, Fmt.n(mainView.size())));
                        list.requestFocus();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void setTab(boolean movedTab) {
        tabMoved = movedTab;
        applyView();
        announce(getString(movedTab ? R.string.tab_moved : R.string.tab_list) + ". "
                + getString(R.string.count_channels, Fmt.n(movedTab ? stagedView.size() : mainView.size())));
    }

    // ------------------------------------------------------------- staging

    private void stage(Channel c) {
        if (!staged.contains(c)) staged.add(c);
        c.selected = true;
        applyView();
        announce(getString(R.string.sel_on, c.name) + ". "
                + getString(R.string.sel_count, Fmt.n(staged.size())));
    }

    private void unstage(Channel c) {
        staged.remove(c);
        c.selected = false;
        applyView();
        announce(getString(R.string.sel_off, c.name) + ". "
                + getString(R.string.sel_count, Fmt.n(staged.size())));
    }

    private void onChannelPressed(int position) {
        final Channel c = adapter.getItem(position);
        if (c == null) return;
        long now = SystemClock.uptimeMillis();
        if (c.id == lastClickId && now - lastClickAt < DOUBLE_MS) {
            lastClickId = -1;
            lastClickAt = 0;
            openQuickMenu(c);
            return;
        }
        lastClickId = c.id;
        lastClickAt = now;
        if (tabMoved) unstage(c); else stage(c);
    }

    /**
     * Long press on a row, or holding the key on it: the same actions the bar holds, run on that
     * one channel. The bar itself keeps working on whatever he has marked.
     */
    private void openChannelMenu(final Channel c) {
        final boolean both = db != null && db.canEditLockSkip();
        final int[] base = both
                ? new int[]{CHAN_ACT_MOVE, CHAN_ACT_DELETE, CHAN_ACT_RENAME, CHAN_ACT_FAV,
                            CHAN_ACT_LOCK, CHAN_ACT_SKIP}
                : new int[]{CHAN_ACT_MOVE, CHAN_ACT_DELETE, CHAN_ACT_RENAME, CHAN_ACT_FAV};
        // «استبدال قناتين» here only when this channel's name repeats in the same file.
        final int[] ids;
        if (hasDuplicateName(c)) {
            ids = java.util.Arrays.copyOf(base, base.length + 1);
            ids[base.length] = CHAN_ACT_SWAP;
        } else {
            ids = base;
        }
        String[] items = new String[ids.length];
        for (int i = 0; i < ids.length; i++) items[i] = actionLabel(ids[i]);
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.quick_title, c.name))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        runOnChannel(ids[which], c);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void runOnChannel(int action, Channel c) {
        switch (action) {
            case CHAN_ACT_DELETE: deleteOneChannel(c); break;
            case CHAN_ACT_RENAME: showRename(c); break;
            case CHAN_ACT_FAV: showFavorite(c); break;
            case CHAN_ACT_LOCK: lockOne(c); break;
            case CHAN_ACT_SKIP: skipOne(c); break;
            case CHAN_ACT_SWAP: showReplaceDialog(c); break;
            default: moveOneChannel(c); break;
        }
    }

    private void openQuickMenu(final Channel c) {
        final String[] items = {
                getString(R.string.btn_rename),
                getString(R.string.btn_favorite),
                getString(R.string.btn_move),
                getString(R.string.btn_delete)
        };
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.quick_title, c.name))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        switch (which) {
                            case 0: showRename(c); break;
                            case 1: showFavorite(c); break;
                            case 2: moveOneChannel(c); break;
                            default: deleteOneChannel(c); break;
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // --------------------------------------------------------- one action menu

    /** The one action the button runs; the dropdown keeps showing it after running. */
    private String chanActionName() {
        switch (chanAction) {
            case CHAN_ACT_DELETE: return getString(R.string.btn_delete);
            case CHAN_ACT_RENAME: return getString(R.string.btn_rename);
            case CHAN_ACT_FAV: return getString(R.string.btn_favorite);
            case CHAN_ACT_LOCK: return getString(R.string.btn_lock);
            case CHAN_ACT_SKIP: return getString(R.string.btn_skip);
            case CHAN_ACT_SWAP: return getString(R.string.replace_two);
            default: return getString(R.string.btn_move);
        }
    }

    /** Asks first, then locks or unlocks every staged channel that the screen shows. */
    private void lockStaged() { lockChannels(stagedInScope()); }

    private void lockOne(Channel c) {
        List<Channel> one = new ArrayList<Channel>();
        one.add(c);
        lockChannels(one);
    }

    private void lockChannels(final List<Channel> inScope) {
        if (inScope.isEmpty()) { announce(getString(R.string.lock_none)); return; }
        // The same rule the toggle uses: any locked channel means the press unlocks them.
        final boolean willLock = store.countLocked(inScope) == 0;
        new AlertDialog.Builder(this)
                .setTitle(willLock ? R.string.lock_title : R.string.unlock_title)
                .setMessage(getString(willLock ? R.string.lock_message : R.string.unlock_message,
                        Fmt.n(inScope.size())))
                .setPositiveButton(willLock ? R.string.btn_lock : R.string.btn_unlock,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { doLock(inScope); }
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void doLock(final List<Channel> inScope) {
        store.beginUndo();
        final boolean on = store.countLocked(inScope) == 0;
        final int n = inScope.size();
        if (n <= 50) {
            store.setLock(inScope, on);
            afterLock(on, n);
            return;
        }
        new BulkProgress(this).start(getString(on ? R.string.lock_title : R.string.unlock_title), n,
                new BulkProgress.Step() {
                    public int run(int from, int to) { return store.setLock(inScope.subList(from, to), on); }
                },
                new Runnable() {
                    public void run() { afterLock(on, n); }
                });
    }

    private void afterLock(boolean on, int n) {
        applyView();
        String said = n == 1
                ? getString(on ? R.string.lock_set_one : R.string.lock_clear_one)
                : getString(on ? R.string.lock_set : R.string.lock_clear, Fmt.n(n));
        announce(said + " " + getString(R.string.fav_saved_hint));
    }

    /** Asks first, then marks every staged channel that the screen shows as skipped, or takes the mark off. */
    private void skipStaged() { skipChannels(stagedInScope()); }

    private void skipOne(Channel c) {
        List<Channel> one = new ArrayList<Channel>();
        one.add(c);
        skipChannels(one);
    }

    private void skipChannels(final List<Channel> inScope) {
        if (inScope.isEmpty()) { announce(getString(R.string.skip_none)); return; }
        final boolean willSkip = store.countSkipped(inScope) == 0;
        new AlertDialog.Builder(this)
                .setTitle(willSkip ? R.string.skip_title : R.string.unskip_title)
                .setMessage(getString(willSkip ? R.string.skip_message : R.string.unskip_message,
                        Fmt.n(inScope.size())))
                .setPositiveButton(willSkip ? R.string.btn_skip : R.string.btn_unskip,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { doSkip(inScope); }
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void doSkip(final List<Channel> inScope) {
        store.beginUndo();
        final boolean on = store.countSkipped(inScope) == 0;
        final int n = inScope.size();
        if (n <= 50) {
            store.setSkip(inScope, on);
            afterSkip(on, n);
            return;
        }
        new BulkProgress(this).start(getString(on ? R.string.skip_title : R.string.unskip_title), n,
                new BulkProgress.Step() {
                    public int run(int from, int to) { return store.setSkip(inScope.subList(from, to), on); }
                },
                new Runnable() {
                    public void run() { afterSkip(on, n); }
                });
    }

    private void afterSkip(boolean on, int n) {
        applyView();
        String said = n == 1
                ? getString(on ? R.string.skip_set_one : R.string.skip_clear_one)
                : getString(on ? R.string.skip_set : R.string.skip_clear, Fmt.n(n));
        announce(said + " " + getString(R.string.fav_saved_hint));
    }

    /** The button says what it holds, not which action happens to be chosen. */
    private void updateChanActionButton() {
        if (btnChanAction != null) {
            btnChanAction.setText(R.string.chan_actions_btn);
        }
    }

    /** Every channel the screen shows, marked or unmarked, in one press. */
    private void toggleSelectAll() {
        final List<Channel> view = tabMoved ? stagedView : mainView;
        if (view.isEmpty()) {
            // Nothing on screen but the move list holds channels: the press clears those,
            // so the button never says "select all" while there is nothing to select.
            List<Channel> inScope = stagedInScope();
            if (inScope.isEmpty()) { announce(getString(R.string.sel_all_empty)); return; }
            for (Channel c : inScope) c.selected = false;
            staged.removeAll(inScope);
            tabMoved = false;
            applyView();
            announce(getString(R.string.sel_none_done, Fmt.n(inScope.size())) + " "
                    + getString(R.string.tab_list));
            return;
        }
        boolean allOn = true;
        for (Channel c : view) {
            if (!c.selected) { allOn = false; break; }
        }
        if (allOn) {
            for (Channel c : view) {
                c.selected = false;
                staged.remove(c);
            }
            tabMoved = false;
            applyView();
            announce(getString(R.string.sel_none_done, Fmt.n(view.size())) + " "
                    + getString(R.string.tab_list));
        } else {
            for (Channel c : view) {
                if (!c.selected) {
                    c.selected = true;
                    if (!staged.contains(c)) staged.add(c);
                }
            }
            // Everything he picked lives in the move list now, so show him that list.
            tabMoved = true;
            applyView();
            announce(getString(R.string.sel_all_done, Fmt.n(stagedView.size())) + " "
                    + getString(R.string.tab_moved));
        }
    }

    /** The select-all button lives on the actions screen now, so its label is worked out there. */
    private void updateSelectAllButton() {
    }

    /** The category dropdown sits at the top of channel management, as the first step. */
    private void openFileMenu() {
        startActivityForResult(new Intent(this, FileOpsActivity.class), REQ_FILE_MENU);
    }

    private void afterFileMenu(Intent data) {
        String action = data == null ? null : data.getStringExtra(FileOpsActivity.EXTRA_ACTION);
        if (action == null) return;
        if ("open".equals(action)) pickAnotherFile();
        else if ("import".equals(action)) pickImportFile();
        else if ("download".equals(action)) showDownloadDialog();
        else if ("merge".equals(action)) showHeldList();
        else if ("tpm".equals(action)) startTpManage();
        else if ("save".equals(action)) { saveFile(new Runnable() {
            public void run() { offerShare(); }
        }); }
        else if ("share".equals(action)) shareFile();
        else if ("saveas".equals(action)) saveAs();
        else if ("restore".equals(action)) confirmRestore();
    }

    private void openSettings() {
        settingsLang = LocaleHelper.getLang(this);
        startActivityForResult(new Intent(this, SettingsActivity.class), REQ_SETTINGS);
    }

    private void afterSettings() {
        if (settingsLang != null && !settingsLang.equals(LocaleHelper.getLang(this))) recreate();
    }

    private void chooseChanAction() {
        final int[] ids = lockSkipActions();
        String[] names = new String[ids.length];
        int checked = 0;
        for (int i = 0; i < ids.length; i++) {
            names[i] = actionLabel(ids[i]);
            if (ids[i] == chanAction) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.sat_action)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        chanAction = ids[which];
                        updateChanActionButton();
                        d.dismiss();
                        announce(chanActionName());
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Move, delete, rename and favourite always; lock and skip only when the file keeps them. */
    private int[] lockSkipActions() {
        boolean both = db != null && db.canEditLockSkip();
        return both
                ? new int[]{CHAN_ACT_MOVE, CHAN_ACT_DELETE, CHAN_ACT_RENAME, CHAN_ACT_FAV,
                            CHAN_ACT_LOCK, CHAN_ACT_SKIP, CHAN_ACT_SWAP}
                : new int[]{CHAN_ACT_MOVE, CHAN_ACT_DELETE, CHAN_ACT_RENAME, CHAN_ACT_FAV,
                            CHAN_ACT_SWAP};
    }

    private String actionLabel(int id) {
        switch (id) {
            case CHAN_ACT_DELETE: return getString(R.string.btn_delete);
            case CHAN_ACT_RENAME: return getString(R.string.btn_rename);
            case CHAN_ACT_FAV: return getString(R.string.btn_favorite);
            case CHAN_ACT_LOCK: return getString(R.string.btn_lock);
            case CHAN_ACT_SKIP: return getString(R.string.btn_skip);
            case CHAN_ACT_SWAP: return getString(R.string.replace_two);
            default: return getString(R.string.btn_move);
        }
    }

    private void runChanAction() {
        boolean both = db != null && db.canEditLockSkip();
        if ((chanAction == CHAN_ACT_LOCK || chanAction == CHAN_ACT_SKIP) && !both) {
            announce(getString(R.string.act_unavailable));
            return;
        }
        switch (chanAction) {
            case CHAN_ACT_DELETE: confirmDelete(); break;
            case CHAN_ACT_RENAME: renameStaged(); break;
            case CHAN_ACT_FAV: favoriteStaged(); break;
            case CHAN_ACT_LOCK: lockStaged(); break;
            case CHAN_ACT_SKIP: skipStaged(); break;
            case CHAN_ACT_SWAP: showReplaceDialog(); break;
            default: showMoveDialog(); break;
        }
    }

    /** Opens the transponder page on the satellite the screen is in. */
    private void startTpManage() {
        SatSession.store = store;
        SatSession.db = db;
        SatSession.changed = false;
        int sat = mode.satScope >= 0 ? mode.satScope : mode.satId;
        Intent i = new Intent(this, TpManageActivity.class);
        i.putExtra(TpManageActivity.EXTRA_SAT, sat);
        startActivityForResult(i, REQ_TP_MANAGE);
    }

    /** Opens the satellite page on the same list the screen holds. */
    private void startSatManage() {
        SatSession.store = store;
        SatSession.db = db;
        SatSession.changed = false;
        try {
            startActivityForResult(new Intent(this, SatManageActivity.class), REQ_SAT_MANAGE);
        } catch (Throwable t) {
            announce(getString(R.string.sat_no_order));
        }
    }

    /** Back from the satellite page: refresh what it changed, nothing is saved yet. */
    private void afterSatManage() {
        SatSession.store = null;
        SatSession.db = null;
        if (!SatSession.changed) return;
        SatSession.changed = false;
        applySatChanges();
    }

    /** Re-reads the list after the satellite page changed something. */
    private void applySatChanges() {
        // a deleted satellite takes its channels with it, so drop any it staged
        java.util.Iterator<Channel> it = staged.iterator();
        while (it.hasNext()) {
            Channel c = it.next();
            if (!store.all(c.type).contains(c)) it.remove();
        }
        if (mode.satScope >= 0 && store.satellite(mode.satScope) == null) mode.satScope = -1;
        applyView();
        updateTpButtons();
    }


    // ---------------------------------------------------------- replace two

    /** True when another channel on the same satellite carries the same name: one satellite only, never across. */
    private boolean hasDuplicateName(Channel c) {
        if (c == null || c.name == null) return false;
        String key = c.name.trim().toLowerCase(java.util.Locale.ROOT);
        if (key.length() == 0) return false;
        for (Channel o : store.all(c.type)) {
            if (o == c || o.name == null || o.satId != c.satId) continue;
            if (o.name.trim().toLowerCase(java.util.Locale.ROOT).equals(key)) return true;
        }
        return false;
    }

    /** Replaces two channels by number: swap their places, or delete the first and move the second into it. */
    private void showReplaceDialog() {
        showReplaceDialog(null);
    }

    /** The same dialog opened from a channel: its number is filled in and the cursor waits in the second field. */
    private void showReplaceDialog(final Channel pressed) {
        // Replacing numbers only makes sense on one satellite's numbering.
        if (mode.satScope < 0) {
            announce(getString(R.string.replace_one_sat));
            return;
        }
        final int type = mode.type();
        View box = getLayoutInflater().inflate(R.layout.dialog_replace, null);
        final EditText first = (EditText) box.findViewById(R.id.editFirst);
        final EditText second = (EditText) box.findViewById(R.id.editSecond);
        final CheckBox del = (CheckBox) box.findViewById(R.id.chkDelete);
        final TextView firstName = (TextView) box.findViewById(R.id.nameFirst);
        final TextView nameSecond = (TextView) box.findViewById(R.id.nameSecond);
        final TextView review = (TextView) box.findViewById(R.id.review);
        if (pressed != null) first.setText(Fmt.n(store.displayNumber(pressed)));
        final Runnable update = new Runnable() {
            public void run() {
                Channel a = store.atPosition(type, Fmt.parse(first.getText().toString()));
                Channel b = store.atPosition(type, Fmt.parse(second.getText().toString()));
                firstName.setText(a == null ? "" : getString(R.string.replace_at_number, a.name));
                nameSecond.setText(b == null ? "" : getString(R.string.replace_at_number, b.name));
                review.setText(replaceReview(a, b, del.isChecked()));
            }
        };
        TextWatcher watch = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { update.run(); }
        };
        first.addTextChangedListener(watch);
        second.addTextChangedListener(watch);
        del.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
                update.run();
                announce(review.getText().toString());
            }
        });
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(R.string.replace_title)
                .setView(box)
                .setPositiveButton(R.string.btn_run, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                ((AlertDialog) d).getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                String t1 = first.getText().toString();
                                String t2 = second.getText().toString();
                                if (Fmt.parse(t1) == Fmt.parse(t2)) {
                                    announce(getString(R.string.replace_same_number));
                                    return;
                                }
                                Channel a = store.atPosition(type, Fmt.parse(t1));
                                Channel b = store.atPosition(type, Fmt.parse(t2));
                                if (a == null || b == null) {
                                    announce(getString(R.string.replace_no_channel));
                                    return;
                                }
                                dlg.dismiss();
                                applyReplace(a, b, del.isChecked());
                            }
                        });
                update.run();
                if (pressed != null) second.requestFocus(); else first.requestFocus();
            }
        });
        dlg.show();
    }

    /** The line that says exactly what the run will do, or empty while the numbers are not two channels. */
    private String replaceReview(Channel a, Channel b, boolean delete) {
        return Replace.review(this, store, a, b, delete);
    }

    /** Opens the list of the names that repeat in this file. */
    private void openDuplicates() {
        DuplicatesSession.store = store;
        DuplicatesSession.db = db;
        try {
            startActivityForResult(new Intent(this, DuplicatesActivity.class), REQ_DUPLICATES);
        } catch (Throwable t) {
            announce(getString(R.string.dup_none_file));
        }
    }

    /** Takes back the last action in the working copy. */
    private void undoLast() {
        if (!store.undo()) { announce(getString(R.string.undo_none)); return; }
        staged.clear();
        for (Channel c : store.all(ChannelStore.TV)) c.selected = false;
        for (Channel c : store.all(ChannelStore.RADIO)) c.selected = false;
        applyView();
        announce(getString(R.string.undo_done));
        list.requestFocus();
    }

    /** Runs the replace on the working copy. Nothing reaches his file until he saves. */
    private void applyReplace(Channel a, Channel b, boolean delete) {
        store.beginUndo();
        if (delete) {
            int changed = store.replaceWith(a, b);
            if (changed < 0) { announce(getString(R.string.replace_no_channel)); return; }
            staged.remove(a);
            a.selected = false;
            applyView();
            announce(getString(R.string.replace_deleted, Fmt.n(changed)));
        } else {
            if (!store.swapPositions(a, b)) { announce(getString(R.string.replace_no_channel)); return; }
            applyView();
            announce(getString(R.string.replace_swapped));
        }
        list.requestFocus();
    }

    // ------------------------------------------------------------------ move

    private void showMoveDialog() {
        final List<Channel> moving = stagedInScope();
        if (moving.isEmpty()) { announce(getString(R.string.move_none)); return; }
        final EditText input = new EditText(this);
        input.setHint(R.string.move_hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.move_title)
                .setMessage(getString(R.string.move_message, Fmt.n(moving.size())))
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        commitStaged(input.getText().toString(), stagedInScope());
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    private void commitStaged(final String text, final List<Channel> moving) {
        if (moving.size() <= 50) {
            afterMove(doCommit(text, moving), moving);
            return;
        }
        // A big move is one reordering step, so the bar fills once it is finished.
        final MoveResult[] out = new MoveResult[1];
        new BulkProgress(this).start(getString(R.string.move_title), 1,
                new BulkProgress.Step() {
                    public int run(int from, int to) {
                        out[0] = doCommit(text, moving);
                        return 1;
                    }
                },
                new Runnable() {
                    public void run() { afterMove(out[0], moving); }
                });
    }

    private MoveResult doCommit(String text, List<Channel> moving) {
        store.beginUndo();
        String typed = text == null ? "" : text.trim();
        int pos = Fmt.parse(typed);
        return pos >= 0
                ? store.commitStaged(new ArrayList<Channel>(moving), pos)
                : store.commitStagedBefore(new ArrayList<Channel>(moving), typed);
    }

    private void afterMove(MoveResult r, List<Channel> moving) {
        if (r == null) return;
        if (r.status == MoveResult.OK) {
            for (Channel c : moving) { c.selected = false; staged.remove(c); }
            tabMoved = staged.isEmpty();
            backToBaseList(moving);
            int at = store.displayNumberAt(moving.isEmpty() ? ChannelStore.TV : moving.get(0).type,
                    r.position);
            announce(r.count == 1
                    ? getString(R.string.move_done_one, Fmt.n(at))
                    : getString(R.string.move_done, Fmt.n(r.count), Fmt.n(at)));
        } else if (r.status == MoveResult.NO_CHANGE) {
            announce(getString(R.string.move_same));
        } else if (r.status == MoveResult.NAME_NOT_FOUND) {
            announce(getString(R.string.move_notfound));
        } else if (r.status == MoveResult.BAD_INPUT) {
            announce(getString(R.string.move_bad));
        } else {
            announce(getString(R.string.move_none));
        }
        list.requestFocus();
    }

    /**
     * After a move the screen shows the whole list again: the search cleared, every filter
     * dropped, and the moved channel in view. He asked to come back to the base list so the
     * channel is seen where it now sits instead of inside the view he searched in.
     */
    private void backToBaseList(List<Channel> moving) {
        int type = mode.type();
        searchQuery = "";
        mode.mode = type == ChannelStore.RADIO ? ViewMode.RADIO_ALL : ViewMode.TV_ALL;
        mode.satScope = -1;
        mode.satId = -1;
        mode.tpId = -1;
        mode.onlyTest = false;
        mode.onlyBroken = false;
        rememberScope();
        tabMoved = false;
        applyView();
        Channel first = moving.isEmpty() ? null : moving.get(0);
        if (first != null && list != null) {
            for (int i = 0; i < mainView.size(); i++) {
                if (mainView.get(i) == first) { list.setSelection(i); break; }
            }
            list.requestFocus();
        }
    }

    /** Long press: move this one channel straight away. */
    private void moveOneChannel(final Channel c) {
        final EditText input = new EditText(this);
        input.setHint(R.string.move_hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(getString(R.string.quick_title, c.name))
                .setMessage(R.string.move_message)
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String typed = input.getText().toString().trim();
                        List<Channel> one = new ArrayList<Channel>();
                        one.add(c);
                        store.beginUndo();
                        MoveResult r = store.moveTo(one, typed);
                        if (r.status == MoveResult.OK) {
                            staged.remove(c);
                            c.selected = false;
                            tabMoved = staged.isEmpty();
                            backToBaseList(one);
                            announce(getString(R.string.move_one_done,
                                    Fmt.n(store.displayNumberAt(c.type, r.position))));
                        } else if (r.status == MoveResult.NO_CHANGE) {
                            announce(getString(R.string.move_same));
                        } else if (r.status == MoveResult.NAME_NOT_FOUND) {
                            announce(getString(R.string.move_notfound));
                        } else {
                            announce(getString(R.string.move_bad));
                        }
                        list.requestFocus();
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    // ---------------------------------------------------------------- delete

    private void confirmDelete() {
        final List<Channel> inScope = stagedInScope();
        if (inScope.isEmpty()) { announce(getString(R.string.delete_none)); return; }
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(getString(R.string.delete_message, Fmt.n(inScope.size())))
                .setPositiveButton(R.string.btn_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        doDelete(new ArrayList<Channel>(inScope));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void doDelete(List<Channel> sel) {
        store.beginUndo();
        int n = store.delete(sel);
        for (Channel c : sel) { staged.remove(c); c.selected = false; }
        applyView();
        if (!staged.isEmpty()) {
            announce(getString(R.string.delete_done_scope, Fmt.n(n), Fmt.n(staged.size())));
        } else if (n == 1) {
            announce(getString(R.string.delete_done_one));
        } else {
            announce(getString(R.string.delete_done, Fmt.n(n)));
        }
        list.requestFocus();
    }

    private void deleteOneChannel(final Channel c) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(getString(R.string.delete_message, Fmt.n(1)))
                .setPositiveButton(R.string.btn_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        List<Channel> one = new ArrayList<Channel>();
                        one.add(c);
                        doDelete(one);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------------------------------------------------------------- rename

    /**
     * The staged channels this screen is showing. The scope is the view he is on, not
     * the whole satellite: in a transponder view an action never reaches the channels
     * of another transponder that he cannot see.
     */
    private List<Channel> stagedInScope() {
        List<Channel> view = store.view(mode);
        java.util.Set<Long> visible = new java.util.HashSet<Long>();
        for (Channel c : view) visible.add(c.id);
        List<Channel> out = new ArrayList<Channel>();
        for (Channel c : staged) if (visible.contains(c.id)) out.add(c);
        return out;
    }

    private void renameStaged() {
        List<Channel> inScope = stagedInScope();
        if (inScope.size() != 1) { announce(getString(R.string.rename_none)); return; }
        showRename(inScope.get(0));
    }

    private void showRename(final Channel c) {
        final EditText input = new EditText(this);
        input.setText(c.name);
        input.setHint(R.string.rename_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.rename_title)
                .setMessage(R.string.rename_message)
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) { announce(getString(R.string.rename_empty)); return; }
                        if (!store.nameField.fits(name)) {
                            // The limit is the file's own, not one number for every format.
                            boolean oneByte = store.nameField.charset.name().indexOf("1256") >= 0;
                            announce(getString(oneByte ? R.string.rename_long_1b : R.string.rename_long,
                                    Fmt.n(store.nameField.maxBytes)));
                            return;
                        }
                        store.beginUndo();
                        store.rename(c, name);
                        applyView();
                        announce(getString(R.string.rename_done, name));
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    // -------------------------------------------------------------- favourite

    private void favoriteStaged() {
        List<Channel> inScope = stagedInScope();
        if (inScope.size() != 1) { announce(getString(R.string.rename_none)); return; }
        showFavorite(inScope.get(0));
    }

    private void showFavorite(final Channel c) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.fav_title)
                .setMessage(R.string.fav_ask)
                .setPositiveButton(R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { chooseFavoriteGroup(c); }
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void chooseFavoriteGroup(final Channel c) {
        final List<String> groups = store.favoriteNames();
        if (groups.isEmpty()) { announce(getString(R.string.fav_none)); return; }
        String[] names = new String[groups.size()];
        for (int i = 0; i < groups.size(); i++) names[i] = Fmt.n(i + 1) + ". " + groups.get(i);
        new AlertDialog.Builder(this)
                .setTitle(R.string.fav_message)
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        store.beginUndo();
                        boolean ok = store.addFavorite(c, which);
                        applyView();
                        announce(ok
                                ? getString(R.string.fav_done, c.name, groups.get(which))
                                : getString(R.string.fav_already));
                        list.requestFocus();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------ encrypted

    private void scanEncrypted() {
        final List<Channel> enc = new ArrayList<Channel>();
        for (Channel c : store.view(mode)) if (c.cas == 1) enc.add(c);
        if (enc.isEmpty()) { announce(getString(R.string.scan_none)); return; }
        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_scan)
                .setMessage(getString(R.string.scan_message, Fmt.n(enc.size())))
                .setPositiveButton(R.string.btn_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        store.beginUndo();
                        int removed = store.delete(enc);
                        for (Channel c : enc) { staged.remove(c); c.selected = false; }
                        applyView();
                        announce(getString(R.string.scan_done, Fmt.n(removed)));
                        list.requestFocus();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ save

    private void saveFile() { saveFile(null); }

    /**
     * Saves the file off the main thread, saying so first and saying when it is on disk.
     * `then` runs on this thread once the file is written, so a caller that closes the
     * screen after saving closes it after the write, not before it.
     */
    private void saveFile(final Runnable then) {
        if (saving) { announce(getString(R.string.save_started)); return; }
        if (!store.isDirty() && !pendingWrite) { announce(getString(R.string.save_nothing)); return; }
        // A name the file cannot hold stops the save here, with the channel's own number,
        // instead of a bare "save failed" after half the work.
        String tooLong = firstChannelNameTooLong();
        if (tooLong != null) { announce(getString(R.string.save_failed_name, tooLong)); return; }

        final boolean mustFlush = store.isDirty() || pendingWrite;
        final boolean hadUndo = store.canUndo();
        final ChannelStore st = store;
        final ChannelDb openDb = db;
        final FileSession sess = session;
        final boolean backup = Prefs.backupBeforeSave(this);
        announce(getString(R.string.save_started));
        saving = true;
        if (mustFlush) pendingWrite = true;
        new Thread(new Runnable() {
            public void run() {
                Throwable failure = null;
                ChannelDb fresh = null;
                try {
                    if (mustFlush) st.flush(openDb);
                    if (openDb != null) openDb.close();
                    sess.save(ChannelsActivity.this, backup);
                    fresh = sess.openDb();
                } catch (Throwable t) {
                    failure = t;
                }
                final Throwable fe = failure;
                final ChannelDb fdb = fresh;
                runOnUiThread(new Runnable() {
                    public void run() { afterSave(fe, fdb, hadUndo, then); }
                });
            }
        }).start();
    }

    /** Says how the save went, and only then lets the caller carry on. */
    private void afterSave(Throwable failure, ChannelDb fresh, boolean hadUndo, Runnable then) {
        saving = false;
        if (failure != null) {
            String tooLong = firstChannelNameTooLong();
            announce(tooLong != null ? getString(R.string.save_failed_name, tooLong)
                    : getString(R.string.save_failed));
            // The open handle went with the write; get one back so the screen still works.
            try { if (db != null) db.close(); } catch (Throwable ignored) { }
            db = null;
            try { db = session.openDb(); } catch (Throwable ignored) { }
            if (db == null) {
                try { db = new AndroidChannelDb(session.dbFile); } catch (Throwable ignored) { }
            }
            return;
        }
        db = fresh;
        pendingWrite = false;
        store.forgetUndo();
        announce(hadUndo ? getString(R.string.save_done) + " " + getString(R.string.save_undo_cleared)
                : getString(R.string.save_done));
        if (then != null) then.run();
    }

    /** The number of the first channel whose name this file cannot hold, or null. */
    private String firstChannelNameTooLong() {
        if (store.nameField == null) return null;
        for (Channel c : store.all(ChannelStore.TV)) {
            if (c.name != null && !store.nameField.fits(c.name)) return Fmt.n(store.displayNumber(c));
        }
        for (Channel c : store.all(ChannelStore.RADIO)) {
            if (c.name != null && !store.nameField.fits(c.name)) return Fmt.n(store.displayNumber(c));
        }
        return null;
    }

    /** True while the screen shows less than the whole list, so the numbers count from one. */
    private boolean isFiltered() {
        return mode.satScope >= 0
                || mode.needsTp()
                || (mode.mode != ViewMode.TV_ALL && mode.mode != ViewMode.RADIO_ALL)
                || searchQuery.length() > 0
                || mode.onlyTest
                || mode.onlyBroken;
    }

    /** After a save the file is on disk, so it can go out to another app. */
    private void offerShare() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.save_done)
                .setPositiveButton(R.string.btn_share, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { shareFile(); }
                })
                .setNegativeButton(R.string.btn_close, null)
                .show();
    }

    /** Hands the file to another app through Android's own share sheet. */
    private void shareFile() {
        if (session == null || session.uri == null) {
            announce(getString(R.string.share_failed));
            return;
        }
        String mime = session.kind == FileSession.KIND_NGZ ? "application/gzip"
                : session.kind == FileSession.KIND_XML ? "text/xml"
                : session.kind == FileSession.KIND_CHL ? "text/plain" : "application/octet-stream";
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(mime);
        send.putExtra(Intent.EXTRA_STREAM, session.uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            if (getPackageManager().queryIntentActivities(send, 0).isEmpty()) {
                announce(getString(R.string.share_none));
                return;
            }
            startActivity(Intent.createChooser(send, getString(R.string.btn_share)));
        } catch (Throwable t) {
            announce(getString(R.string.share_failed));
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "";
        }
    }


    // ------------------------------------------------------------ favourites
    private void showFavourites() {
        boolean canGroups = db != null && db.canEditFavouriteGroups();
        final String[] items = canGroups
                ? new String[]{getString(R.string.fav_groups_title), getString(R.string.fav_channels)}
                : new String[]{getString(R.string.fav_channels)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.fav_menu)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        boolean groupsFirst = db != null && db.canEditFavouriteGroups();
                        if (groupsFirst && which == 0) showFavGroups();
                        else pickFavGroup();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showFavGroups() {
        final List<String> names = store.favoriteNames();
        if (names.isEmpty()) { announce(getString(R.string.fav_no_groups)); return; }
        String[] labels = new String[names.size()];
        for (int i = 0; i < names.size(); i++) {
            labels[i] = Fmt.n(i + 1) + ". " + names.get(i) + "  (" + Fmt.n(groupSize(i)) + ")";
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.fav_groups_title)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { favGroupActions(which); }
                })
                .setNeutralButton(R.string.fav_new_group, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { newFavGroup(); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private int groupSize(int group) {
        return store.favouriteChannels(group, ChannelStore.TV).size()
                + store.favouriteChannels(group, ChannelStore.RADIO).size();
    }

    private void favGroupActions(final int index) {
        final List<String> names = store.favoriteNames();
        final String[] items = {
                getString(R.string.fav_up),
                getString(R.string.fav_down),
                getString(R.string.fav_move_num),
                getString(R.string.fav_rename),
                getString(R.string.fav_channels)
        };
        new AlertDialog.Builder(this)
                .setTitle(names.get(index))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) moveFavGroup(index, index);
                        else if (which == 1) moveFavGroup(index, index + 2);
                        else if (which == 2) askFavGroupPosition(index);
                        else if (which == 3) renameFavGroup(index);
                        else showFavChannels(index);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void askFavGroupPosition(final int index) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.fav_ask_pos)
                .setView(input)
                .setPositiveButton(R.string.btn_ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int pos = Fmt.parse(input.getText().toString());
                        if (pos > 0) moveFavGroup(index, pos);
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    private void moveFavGroup(int from, int to) {
        List<String> names = new ArrayList<String>(store.favoriteNames());
        int n = names.size();
        if (to < 1 || to > n || to == from + 1) { announce(getString(R.string.fav_no_move)); return; }
        List<Integer> order = new ArrayList<Integer>();
        for (int i = 0; i < n; i++) order.add(i);
        order.remove(from);
        order.add(to - 1, from);
        int[] newOrder = new int[n];
        List<String> reordered = new ArrayList<String>();
        for (int i = 0; i < n; i++) {
            newOrder[i] = order.get(i);
            reordered.add(names.get(newOrder[i]));
        }
        db.setFavouriteGroups(newOrder, reordered);
        store.setFavoriteNames(reordered);
        pendingWrite = true;
        announce(getString(R.string.fav_moved, reordered.get(to - 1), Fmt.n(to)) + " " + getString(R.string.fav_saved_hint));
        showFavGroups();
    }

    private void renameFavGroup(final int index) {
        final EditText input = new EditText(this);
        input.setText(store.favoriteNames().get(index));
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.fav_ask_name)
                .setView(input)
                .setPositiveButton(R.string.btn_ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) return;
                        List<String> names = new ArrayList<String>(store.favoriteNames());
                        names.set(index, name);
                        int n = names.size();
                        int[] order = new int[n];
                        for (int i = 0; i < n; i++) order[i] = i;
                        db.setFavouriteGroups(order, names);
                        store.setFavoriteNames(names);
                        pendingWrite = true;
                        announce(getString(R.string.fav_renamed, name) + " " + getString(R.string.fav_saved_hint));
                        showFavGroups();
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    private void newFavGroup() {
        List<String> names = store.favoriteNames();
        int free = -1;
        for (int i = 0; i < names.size(); i++) {
            if (groupSize(i) == 0) { free = i; break; }
        }
        if (free < 0) { announce(getString(R.string.fav_none_left)); return; }
        renameFavGroup(free);
    }

    private void pickFavGroup() {
        final List<String> names = store.favoriteNames();
        if (names.isEmpty()) { announce(getString(R.string.fav_no_groups)); return; }
        String[] labels = new String[names.size()];
        for (int i = 0; i < names.size(); i++) labels[i] = Fmt.n(i + 1) + ". " + names.get(i);
        new AlertDialog.Builder(this)
                .setTitle(R.string.fav_channels)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { showFavChannels(which); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showFavChannels(final int group) {
        final int type = mode.type();
        final List<Channel> members = favMembers(group, type);
        if (members.isEmpty()) { announce(getString(R.string.fav_group_empty)); return; }
        String[] labels = new String[members.size()];
        for (int i = 0; i < members.size(); i++) labels[i] = Fmt.n(i + 1) + ". " + members.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle(store.favoriteNames().get(group))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { favChannelActions(group, type, members, which); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private List<Channel> favMembers(int group, int type) {
        List<Channel> members = store.favouriteChannels(group, type);
        List<Long> ids = new ArrayList<Long>();
        try {
            if (db != null) ids = db.loadFavouriteOrder(group);
        } catch (Throwable ignored) {
        }
        if (ids.isEmpty()) return members;
        List<Channel> ordered = new ArrayList<Channel>();
        for (Long id : ids) {
            for (Channel c : members) if (c.id == id) { ordered.add(c); break; }
        }
        for (Channel c : members) if (!ordered.contains(c)) ordered.add(c);
        return ordered;
    }

    private void favChannelActions(final int group, final int type, final List<Channel> members, final int index) {
        final String[] items = {
                getString(R.string.fav_up),
                getString(R.string.fav_down),
                getString(R.string.fav_move_num)
        };
        new AlertDialog.Builder(this)
                .setTitle(members.get(index).name)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) moveFavChannel(group, type, members, index, index);
                        else if (which == 1) moveFavChannel(group, type, members, index, index + 2);
                        else {
                            final EditText input = new EditText(ChannelsActivity.this);
                            input.setInputType(InputType.TYPE_CLASS_NUMBER);
                            AskInput.show(new AlertDialog.Builder(ChannelsActivity.this)
                                    .setTitle(R.string.fav_ask_pos)
                                    .setView(input)
                                    .setPositiveButton(R.string.btn_ok, new DialogInterface.OnClickListener() {
                                        public void onClick(DialogInterface dd, int w) {
                                            int pos = Fmt.parse(input.getText().toString());
                                            if (pos > 0) moveFavChannel(group, type, members, index, pos);
                                        }
                                    })
                                    .setNegativeButton(R.string.cancel, null), input);
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void moveFavChannel(int group, int type, List<Channel> members, int from, int to) {
        if (to < 1 || to > members.size() || to == from + 1) { announce(getString(R.string.fav_no_move)); return; }
        List<Channel> ordered = new ArrayList<Channel>(members);
        Channel moved = ordered.remove(from);
        ordered.add(to - 1, moved);
        List<Long> ids = new ArrayList<Long>();
        try {
            if (db != null) ids = db.loadFavouriteOrder(group);
        } catch (Throwable ignored) {
        }
        if (!ids.isEmpty()) {
            List<Long> want = new ArrayList<Long>();
            for (Channel c : ordered) want.add(c.id);
            db.setFavouriteOrder(group, want);
            pendingWrite = true;
        } else {
            store.applyFavouriteOrder(ordered, type);
        }
        announce(getString(R.string.fav_moved, moved.name, Fmt.n(to)) + " " + getString(R.string.fav_saved_hint));
        showFavChannels(group);
    }

    // --- transponder list: download, import, compare, merge ---------------

    /** One dialog for the three ways in: our list, a public site, or a file on the device. */
    private void showDownloadDialog() {
        View view = getLayoutInflater().inflate(R.layout.dialog_tp_download, null);
        final RadioGroup srcGroup = (RadioGroup) view.findViewById(R.id.srcGroup);
        final RadioGroup destGroup = (RadioGroup) view.findViewById(R.id.destGroup);
        final Spinner satSpinner = (Spinner) view.findViewById(R.id.satSpinner);
        final TextView destHint = (TextView) view.findViewById(R.id.destHint);
        final RadioButton rbOwn = (RadioButton) view.findViewById(R.id.rbOwn);
        final RadioButton rbSite = (RadioButton) view.findViewById(R.id.rbSite);
        final RadioButton rbFile = (RadioButton) view.findViewById(R.id.rbFile);

        final List<Satellite> sats = new ArrayList<Satellite>();
        List<String> satNames = new ArrayList<String>();
        for (Satellite s : store.satellites()) {
            if (!s.hasPosition()) continue;
            sats.add(s);
            satNames.add(s.name + " " + TpPos.label(s.posTenths));
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, satNames);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        satSpinner.setAdapter(adapter);

        boolean canAdd = db != null && db.canAddTransponders();
        final RadioButton rbMem = (RadioButton) view.findViewById(R.id.rbMem);
        // A source or a destination the open file cannot use is taken off the dialog, not greyed.
        if (!TpConfig.hasOwnList()) rbOwn.setVisibility(View.GONE);
        if (sats.isEmpty()) rbSite.setVisibility(View.GONE);
        if (!canAdd) {
            rbMem.setVisibility(View.GONE);
            rbFile.setChecked(true);
        }
        // our own list is the default source; the public site stays the second choice
        if (TpConfig.hasOwnList()) rbOwn.setChecked(true);
        else if (!sats.isEmpty()) rbSite.setChecked(true);
        satSpinner.setVisibility(rbSite.isChecked() ? View.VISIBLE : View.GONE);
        destHint.setVisibility(rbFile.isChecked() ? View.GONE : View.VISIBLE);

        srcGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int id) {
                satSpinner.setVisibility(id == R.id.rbSite ? View.VISIBLE : View.GONE);
            }
        });
        destGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int id) {
                destHint.setVisibility(id == R.id.rbMem ? View.VISIBLE : View.GONE);
            }
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.tp_dl_title)
                .setView(view)
                .setPositiveButton(R.string.tp_btn_download, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        boolean site = rbSite.isChecked();
                        boolean toFile = rbFile.isChecked();
                        int index = satSpinner.getSelectedItemPosition();
                        Satellite sat = (index >= 0 && index < sats.size()) ? sats.get(index) : null;
                        if (site && sat == null) { announce(getString(R.string.tp_failed)); return; }
                        startFetch(site, sat, toFile);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void startFetch(final boolean site, final Satellite sat, final boolean toFile) {
        announce(getString(R.string.tp_downloading));
        final TpSource source = site
                ? new SiteTpSource(TpConfig.SITE_ID, TpConfig.siteUrl(sat.posTenths), sat.posTenths, sat.name)
                : new OurTpSource(TpConfig.LIST_URL);
        Thread worker = new Thread(new Runnable() {
            public void run() {
                final TpResult result = source.fetch(http, tpCache);
                runOnUiThread(new Runnable() {
                    public void run() { onFetchDone(result, toFile, false); }
                });
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    private void pickImportFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }

    /** Reads the picked file into memory; it is never copied anywhere. */
    private void importFrom(Uri uri) {
        byte[] data = null;
        String name = "list.xml";
        try {
            ContentResolver cr = getContentResolver();
            InputStream in = cr.openInputStream(uri);
            if (in != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > MAX_IMPORT) break;
                }
                in.close();
                data = out.toByteArray();
            }
        } catch (Exception ignored) {
        }
        String shown = uri.getLastPathSegment();
        if (shown != null && shown.length() > 0) name = shown;
        TpResult result = new FileTpSource(data, name).fetch(null, null);
        onFetchDone(result, false, true);
    }

    private void onFetchDone(TpResult result, boolean toFile, boolean fromImport) {
        if (result == null || !result.hasList()) {
            boolean bad = result != null && result.status == TpResult.BAD_RESPONSE;
            announce(getString(bad ? R.string.tp_bad_response : R.string.tp_failed));
            return;
        }
        if (result.status == TpResult.BAD_RESPONSE) {
            announce(getString(R.string.tp_bad_response));
            return;
        }
        if (result.status == TpResult.FROM_CACHE) {
            announce(getString(R.string.tp_failed));
            return;
        }
        heldList = result.list;
        updateTpButtons();
        heldRaw = result.raw;
        mergeFromImport = fromImport;
        if (result.status == TpResult.NOT_MODIFIED) {
            announce(getString(R.string.tp_unchanged, dateText(heldList.date)));
        } else if (!fromImport) {
            announce(getString(R.string.tp_loaded, dateText(heldList.date), sourceText(heldList),
                    Fmt.n(heldList.entries.size())));
        }
        if (toFile && heldRaw != null) saveListToDevice(heldRaw);
        showMergePreview();
    }

    private String sourceText(TpList list) {
        if (list == null) return "";
        String name = list.sourceName;
        if (name == null || name.length() == 0) name = getString(R.string.tp_src_own);
        return name;
    }

    private String dateText(String date) {
        return date == null || date.length() == 0 ? "-" : date;
    }

    /** The chosen satellites by name and position, for the line at the top of the merge window. */
    private String satelliteNames(TpList list, List<Integer> positions) {
        Map<Integer, String> names = list.satelliteNames();
        StringBuilder b = new StringBuilder();
        for (Integer pos : positions) {
            if (b.length() > 0) b.append(", ");
            String name = names.get(pos);
            String where = Fmt.n(TpPos.label(pos.intValue()));
            if (name == null || name.length() == 0) b.append(where);
            else b.append(name).append(" ").append(where);
        }
        return b.toString();
    }

    private void saveListToDevice(byte[] raw) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/xml");
        i.putExtra(Intent.EXTRA_TITLE, "tplist.xml");
        startActivityForResult(i, REQ_SAVE_LIST);
    }

    private void writeListTo(Uri uri) {
        if (heldRaw == null) return;
        try {
            java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt");
            if (out == null) { announce(getString(R.string.tp_failed)); return; }
            out.write(heldRaw);
            out.close();
            String name = uri.getLastPathSegment();
            announce(getString(R.string.tp_saved, name == null ? "" : name));
        } catch (Exception e) {
            announce(getString(R.string.tp_failed));
        }
    }

    /** The list he already holds, compared against the open file. */
    /** Merge has nothing to say until a transponder file has been loaded or imported. */
    private void updateTpButtons() {
        // the merge button lives in the file menu now, so there is nothing to hide here
    }

    private void showHeldList() {
        if (heldList == null) { showDownloadDialog(); return; }
        showMergePreview();
    }

    /**
     * Nothing is merged before he chooses: a list can hold every satellite it knows,
     * and the picker opens with none of them ticked. A list that speaks about a single
     * satellite skips the page, because there is nothing to choose.
     */
    private void showMergePreview() {
        if (heldList == null || db == null) return;
        List<Integer> positions = heldList.positions();
        if (positions.size() > 1) {
            TpPickActivity.pending = heldList;
            startActivityForResult(new Intent(this, TpPickActivity.class), REQ_PICK_SATS);
            return;
        }
        showPlanFor(positions);
    }

    /** The merge window, worked out on the satellites he chose and nothing else. */
    private void showPlanFor(List<Integer> positions) {
        final TpList list = heldList.filter(positions);
        final MergePlan plan = store.planMerge(list, db);
        if (plan.status == MergePlan.CANNOT_ADD) { showInfo(getString(R.string.tp_cannot_add)); return; }
        if (plan.isEmpty()) { showInfo(getString(R.string.tp_merge_nothing)); return; }

        View view = getLayoutInflater().inflate(R.layout.dialog_tp_merge, null);
        TextView source = (TextView) view.findViewById(R.id.tpSource);
        source.setText(getString(R.string.tp_source_line, sourceText(list), dateText(list.date)));
        TextView sats = (TextView) view.findViewById(R.id.tpSats);
        sats.setText(getString(R.string.tp_selected_sats, satelliteNames(list, positions)));
        TextView summary = (TextView) view.findViewById(R.id.tpSummary);
        summary.setText(getString(R.string.tp_merge_summary, Fmt.n(plan.newEntries.size()),
                Fmt.n(plan.changes.size()), Fmt.n(plan.extras.size())));
        ListView box = (ListView) view.findViewById(R.id.tpList);
        final List<String> lines = new ArrayList<String>();
        final List<Boolean> heads = new ArrayList<Boolean>();

        if (!plan.newEntries.isEmpty()) {
            lines.add(getString(R.string.tp_sec_new));
            heads.add(Boolean.TRUE);
            for (TpEntry e : plan.newEntries) {
                lines.add(TpPos.label(e.posTenths) + "  " + e.params());
                heads.add(Boolean.FALSE);
            }
        }
        if (!plan.changes.isEmpty()) {
            lines.add(getString(R.string.tp_sec_changed));
            heads.add(Boolean.TRUE);
            for (MergePlan.Change c : plan.changes) {
                lines.add(getString(R.string.tp_change_line,
                        c.satLabel + " " + c.tp.freq, c.oldParams(), c.newParams()));
                heads.add(Boolean.FALSE);
            }
        }
        if (!plan.extras.isEmpty()) {
            lines.add(getString(R.string.tp_sec_extra));
            heads.add(Boolean.TRUE);
            for (Transponder t : plan.extras) {
                Satellite sat = store.satellite(t.satId);
                String label = sat == null ? "" : sat.name + " ";
                lines.add(label + t.label());
                heads.add(Boolean.FALSE);
            }
        }
        if (!plan.blockedPositions.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (Integer pos : plan.blockedPositions) {
                if (b.length() > 0) b.append(", ");
                b.append(TpPos.label(pos.intValue()));
            }
            lines.add(getString(R.string.tp_no_position, b.toString()));
            heads.add(Boolean.FALSE);
        }
        box.setAdapter(new MergeAdapter(this, lines, heads));

        new AlertDialog.Builder(this)
                .setTitle(R.string.tp_merge_title)
                .setView(view)
                .setPositiveButton(R.string.tp_btn_merge, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { applyMergePlan(plan); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void applyMergePlan(MergePlan plan) {
        int added = store.applyMerge(db, plan);
        if (added < 0) { showInfo(getString(R.string.tp_cannot_add)); return; }
        try {
            session.save(this, Prefs.backupBeforeSave(this));
        } catch (IOException e) {
            showInfo(getString(R.string.tp_failed));
            return;
        }
        applyView();
        // An entry whose satellite is not in this file is skipped by the file itself, so
        // the count he hears is what the file took, and the rest is said out loud.
        int skipped = plan.newEntries.size() - added;
        String lang = LocaleHelper.getLang(this);
        String rest = "";
        if (skipped > 0) {
            String counted = Lang.AR.equals(Lang.normalize(lang)) ? Fmt.n(skipped) : TpCount.of(skipped, lang);
            rest = " " + getString(R.string.tp_merge_skipped, counted);
        }
        if (mergeFromImport) {
            announce(getString(R.string.tp_import_added, TpCount.of(added, lang)) + rest);
        } else {
            announce(getString(R.string.tp_merge_done, TpCount.of(added, lang),
                    Fmt.n(plan.changes.size())) + rest);
        }
    }

    private void showInfo(String text) {
        new AlertDialog.Builder(this)
                .setMessage(text)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    /** Draws the compare list one row at a time, so a long list costs nothing to open. */
    private static final class MergeAdapter extends BaseAdapter {
        private final android.content.Context ctx;
        private final List<String> lines;
        private final List<Boolean> heads;

        MergeAdapter(android.content.Context ctx, List<String> lines, List<Boolean> heads) {
            this.ctx = ctx;
            this.lines = lines;
            this.heads = heads;
        }

        public int getCount() { return lines.size(); }

        public Object getItem(int position) { return lines.get(position); }

        public long getItemId(int position) { return position; }

        public View getView(int position, View convert, ViewGroup parent) {
            TextView v = (TextView) (convert != null ? convert
                    : android.view.LayoutInflater.from(ctx)
                    .inflate(android.R.layout.simple_list_item_1, parent, false));
            v.setText(lines.get(position));
            v.setTextSize(15);
            boolean head = heads.get(position).booleanValue();
            v.setTypeface(null, head ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            v.setPadding(8, 6, 8, 6);
            return v;
        }
    }

    // ------------------------------------------------------------- arabize

    private void startArabize() {
        if (session == null) return;
        // Choosing a name for every channel of a big file takes a moment; it runs off the
        // main thread, and he hears that it started before the screen goes quiet.
        announce(getString(R.string.arabize_working));
        final ChannelStore st = store;
        new Thread(new Runnable() {
            public void run() {
                final ArabicDict dict = ArabicDict.parse(rawText(R.raw.arabic_dict));
                final ArabicWords words = ArabicWords.parse(rawText(R.raw.arabic_words));
                final List<com.programstec.channeleditor.core.Channel> every =
                        new ArrayList<com.programstec.channeleditor.core.Channel>();
                every.addAll(st.all(ChannelStore.TV));
                every.addAll(st.all(ChannelStore.RADIO));
                int saved = Prefs.arabizeMethod(ChannelsActivity.this);
                Arabize.Method method = saved == 1 ? Arabize.Method.DICT
                        : saved == 2 ? Arabize.Method.RULES : Arabize.Method.WORDS;
                final List<Arabize.Proposal> props =
                        Arabize.run(every, dict, words, method, st.nameField);
                int unknowns = 0, changes = 0;
                for (Arabize.Proposal p : props) {
                    if (p.source == Arabize.Source.UNTRANSLATED) unknowns++;
                    if (p.changesName()) changes++;
                }
                final int unknownCount = unknowns;
                final int changeCount = changes;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        ArabizeSession.dict = dict;
                        ArabizeSession.words = words;
                        ArabizeSession.channels = every;
                        if (changeCount == 0) { announce(getString(R.string.arabize_none)); return; }
                        askArabizeMethod(props, unknownCount);
                    }
                });
            }
        }).start();
    }

    /** The method he picks before the review screen opens. */
    private void askArabizeMethod(final List<Arabize.Proposal> props, int unknowns) {
        final boolean[] online = {false};
        final int unknownCount = unknowns;
        new AlertDialog.Builder(this)
                .setTitle(R.string.arabize_title)
                .setSingleChoiceItems(new CharSequence[]{
                        getString(R.string.arabize_dict) + " — " + getString(R.string.arabize_dict_desc),
                        getString(R.string.arabize_online) + " — " + getString(R.string.arabize_online_desc)
                }, 0, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { online[0] = which == 1; }
                })
                .setPositiveButton(R.string.arabize_start, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { runArabize(props, online[0]); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** A raw resource as text, or an empty string when it cannot be read. */
    private String rawText(int id) {
        try {
            java.io.InputStream in = getResources().openRawResource(id);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return new String(out.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    private void runArabize(final List<Arabize.Proposal> props, final boolean online) {
        if (!online) { openReview(props); return; }
        announce(getString(R.string.arabize_running));
        new Thread(new Runnable() {
            public void run() {
                OnlineTranslate t = new OnlineTranslate();
                boolean failed = false;
                for (int i = 0; i < props.size(); i++) {
                    Arabize.Proposal p = props.get(i);
                    if (p.source != Arabize.Source.UNTRANSLATED) continue;
                    String out = t.translate(p.original);
                    if (t.failed) { failed = true; break; }
                    if (out != null && out.trim().length() > 0 && Arabize.hasArabic(out)) {
                        props.set(i, Arabize.withName(p, out, store.nameField));
                    }
                }
                final boolean f = failed;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (f) announce(getString(R.string.arabize_online_failed));
                        openReview(props);
                    }
                });
            }
        }).start();
    }

    private void openReview(List<Arabize.Proposal> props) {
        ArabizeSession.proposals = props;
        ArabizeSession.field = store.nameField;
        ArabizeSession.accepted = false;
        Intent i = new Intent(this, ArabizeActivity.class);
        startActivityForResult(i, REQ_ARABIZE);
    }

    private void changeLanguage() {
        LocaleHelper.showChoice(this, null);
    }

    /** Puts the file back to the copy the app kept for it, after a yes. */
    private void confirmRestore() {
        if (session == null) return;
        if (!session.hasBackup()) { announce(getString(R.string.restore_none)); return; }
        new AlertDialog.Builder(this)
                .setTitle(R.string.restore_title)
                .setMessage(R.string.restore_message)
                .setPositiveButton(R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { doRestore(); }
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void doRestore() {
        if (session == null) return;
        try {
            session.restore(this);
            session = FileSession.open(this, session.uri);
            db = session.openDb();
            store.load(db);
            store.nameField = session.nameField();
            applyView();
            announce(getString(R.string.restore_done));
        } catch (Throwable t) {
            announce(getString(R.string.restore_failed));
        }
    }

    private void pickAnotherFile() {
        if (store.isDirty() || pendingWrite) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.app_title_full)
                    .setMessage(R.string.unsaved_exit)
                    .setNeutralButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            saveFile(new Runnable() {
                                public void run() { startPick(); }
                            });
                        }
                    })
                    .setNegativeButton(R.string.no_save, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { startPick(); }
                    })
                    .setPositiveButton(R.string.cancel, null)
                    .show();
            return;
        }
        startPick();
    }

    /** Picks a name and place with the system create-document picker. */
    private void saveAs() {
        if (session == null) return;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(session.kind == FileSession.KIND_NGZ ? "application/gzip"
                : session.kind == FileSession.KIND_XML ? "text/xml"
                : session.kind == FileSession.KIND_CHL ? "text/plain" : "application/octet-stream");
        i.putExtra(Intent.EXTRA_TITLE, datedSave
                ? SaveName.dated(session.displayName, SaveName.today())
                : session.displayName);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_SAVE_AS);
        } catch (Throwable t) {
            announce(getString(R.string.save_as_failed));
        }
    }

    private void onSaveAsPicked(final Uri uri, int flags) {
        int take = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(uri, take);
        } catch (Exception ignored) {
        }
        if (FileSession.existsNonEmpty(this, uri)) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.overwrite_title)
                    .setMessage(R.string.overwrite_message)
                    .setPositiveButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { doSaveAs(uri); }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return;
        }
        doSaveAs(uri);
    }

    private void doSaveAs(Uri uri) {
        try {
            String name = FileSession.displayName(this, uri);
            session = session.saveAs(this, uri, name);
            pendingWrite = false;
            datedSave = false;
            getSharedPreferences(LocaleHelper.PREFS, MODE_PRIVATE)
                    .edit().putString("last_uri", uri.toString()).apply();
            Intent self = getIntent();
            if (self != null) {
                Intent copy = new Intent(self);
                copy.setData(uri);
                setIntent(copy);
            }
            announce(getString(R.string.save_as_done, name));
        } catch (Throwable t) {
            announce(getString(R.string.save_as_failed));
        }
    }

    private void startPick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(i, REQ_OPEN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ACTIONS) {
            if (resultCode == RESULT_OK && data != null) runAction(data.getIntExtra(ActionsActivity.EXTRA_ACTION, 0));
            return;
        }
        if (requestCode == REQ_ARABIZE) {
            if (resultCode == RESULT_OK) {
                applyView();
                datedSave = true;
                saveAs();
            }
            return;
        }
        if (requestCode == REQ_DUPLICATES) {
            applyView();
            updateTpButtons();
            return;
        }
        if (requestCode == REQ_TP_MANAGE) {
            afterSatManage();
            updateTpButtons();
            announce(getString(R.string.count_channels, Fmt.n(mainView.size())));
            return;
        }
        if (requestCode == REQ_SAT_MANAGE) {
            afterSatManage();
            return;
        }
        if (requestCode == REQ_FILE_MENU) {
            afterFileMenu(data);
            return;
        }
        if (requestCode == REQ_SETTINGS) {
            afterSettings();
            return;
        }
        if (requestCode == REQ_PICK_SATS) {
            TpPickActivity.pending = null;
            if (resultCode != RESULT_OK || data == null) return;
            int[] picked = data.getIntArrayExtra(TpPickActivity.EXTRA_POSITIONS);
            if (picked == null || picked.length == 0) return;
            List<Integer> chosen = new ArrayList<Integer>();
            for (int i = 0; i < picked.length; i++) chosen.add(Integer.valueOf(picked[i]));
            showPlanFor(chosen);
            return;
        }
        if (requestCode == REQ_IMPORT) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            importFrom(data.getData());
            return;
        }
        if (requestCode == REQ_SAVE_LIST) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            writeListTo(data.getData());
            return;
        }
        if (requestCode == REQ_SAVE_AS) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            onSaveAsPicked(data.getData(), data.getFlags());
            return;
        }
        if (requestCode != REQ_OPEN || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (Exception ignored) {
        }
        Intent i = new Intent(this, ChannelsActivity.class);
        i.setData(uri);
        startActivity(i);
        finish();
    }

    @Override
    public void onBackPressed() {
        if (store.isDirty() || pendingWrite) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.app_title_full)
                    .setMessage(R.string.unsaved_exit)
                    .setNeutralButton(R.string.btn_save, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            saveFile(new Runnable() {
                                public void run() { finish(); }
                            });
                        }
                    })
                    .setNegativeButton(R.string.no_save, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { finish(); }
                    })
                    .setPositiveButton(R.string.cancel, null)
                    .show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // A save in flight closes the handle itself when it is done.
        // A cached file keeps its database open, so coming back to it costs nothing.
        if (!saving && db != null && !SessionCache.holds(db)) { db.close(); db = null; }
        if (isFinishing()) Sections.uri = null;
    }

    private void announce(final String text) {
        if (text == null || text.length() == 0) return;
        status.setText(text);
        // One explicit announcement per action, posted so that a dialog which is
        // closing has left the screen first: a live region inside a dialog callback
        // was heard by nobody, and the same sentence twice in a row changed nothing
        // to announce. announceForAccessibility speaks every time.
        status.postDelayed(new Runnable() {
            public void run() { status.announceForAccessibility(text); }
        }, ANNOUNCE_MS);
    }

    // ------------------------------------------------------------- typing a number

    /** Typed digits go to the list itself: he stands on a row and types 122. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (handleNumberKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    private boolean handleNumberKey(KeyEvent e) {
        if (list == null) return false;
        View focus = getCurrentFocus();
        if (focus == null) return false;
        if (focus instanceof EditText) return false;
        if (focus != list && focus.getParent() != list) return false;
        int action = e.getAction();
        int digit = digitOf(e);
        if (digit >= 0) {
            if (action != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return true;
            typedDigits.append((char) ('0' + digit));
            holdDigits();
            goToTypedNumber();
            return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_DEL) {
            if (typedDigits.length() == 0) return false;
            if (action != KeyEvent.ACTION_DOWN) return true;
            typedDigits.setLength(typedDigits.length() - 1);
            holdDigits();
            if (typedDigits.length() > 0) goToTypedNumber();
            return true;
        }
        // Any other key ends the number, so the next digit starts a new one.
        if (action == KeyEvent.ACTION_DOWN && typedDigits.length() > 0) {
            typedDigits.setLength(0);
            digitHandler.removeCallbacks(digitReset);
        }
        return false;
    }

    /** Western, Arabic-Indic and extended Arabic-Indic digits all count. */
    private static int digitOf(KeyEvent e) {
        int k = e.getKeyCode();
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return k - KeyEvent.KEYCODE_0;
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return k - KeyEvent.KEYCODE_NUMPAD_0;
        int c = e.getUnicodeChar();
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 0x0660 && c <= 0x0669) return c - 0x0660;
        if (c >= 0x06F0 && c <= 0x06F9) return c - 0x06F0;
        return -1;
    }

    private void holdDigits() {
        digitHandler.removeCallbacks(digitReset);
        digitHandler.postDelayed(digitReset, DIGIT_HOLD_MS);
    }

    private void goToTypedNumber() {
        int wanted = 0;
        for (int i = 0; i < typedDigits.length(); i++) {
            wanted = wanted * 10 + (typedDigits.charAt(i) - '0');
            if (wanted > 999999) { typedDigits.setLength(0); return; }
        }
        if (wanted < 1) return;
        jumpTo(wanted);
    }

    /** Puts the list on that channel number without touching the file. */
    private void jumpTo(int wanted) {
        String said = jumpToRow(wanted, true);
        announce(said == null ? getString(R.string.jump_none) : said);
    }

    /** Puts the list on its first row, so a satellite opens at its own first channel. */
    private void startAtFirstChannel() {
        if (list == null || mainView.isEmpty()) return;
        list.setSelection(0);
    }

    /** Finds the row holding that channel number; null when the view has no such number. */
    private String jumpToRow(int wanted, boolean takeFocus) {
        List<Channel> view = tabMoved ? stagedView : mainView;
        for (int i = 0; i < view.size(); i++) {
            int shown = tabMoved ? i + 1 : store.displayNumber(view.get(i));
            if (shown == wanted) {
                list.setSelection(i);
                if (takeFocus) list.requestFocus();
                return rowText(view.get(i), i);
            }
        }
        return null;
    }

    // ------------------------------------------------------------ search by name

    private void onSearchButton() {
        if (searchQuery.length() > 0) {
            searchQuery = "";
            applyView();
            announce(getString(R.string.count_channels, Fmt.n(mainView.size())));
            return;
        }
        showSearchDialog();
    }

    private void updateSearchButton() {
        if (btnSearch != null) {
            btnSearch.setText(searchQuery.length() > 0 ? R.string.search_clear : R.string.btn_search);
        }
    }

    /** One box, for names only; the list behind it narrows as he types. */
    private void showSearchDialog() {
        final EditText input = new EditText(this);
        input.setHint(R.string.search_hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(searchQuery);
        input.setSelection(input.getText().length());
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                String typed = s == null ? "" : s.toString().trim();
                int number = Fmt.parse(typed);
                if (typed.length() > 0 && number >= 1) {
                    // A number is a channel number, not a name: go there and leave the view whole.
                    searchQuery = "";
                    applyView();
                    String said = jumpToRow(number, false);
                    input.announceForAccessibility(said == null ? getString(R.string.jump_none) : said);
                    return;
                }
                searchQuery = s == null ? "" : s.toString();
                applyView();
                announce(mainView.isEmpty()
                        ? getString(R.string.search_none)
                        : getString(R.string.count_channels, Fmt.n(mainView.size())));
            }
        });
        AlertDialog dlg = AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.btn_search)
                .setView(input)
                .setPositiveButton(R.string.btn_close, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { backToList(); }
                }), input);
    }

    /** One number field, for the channel number alone; it goes there as he types. */
    private void showNumberSearchDialog() {
        final EditText input = new EditText(this);
        input.setHint(R.string.search_num_hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                int number = Fmt.parse(s == null ? "" : s.toString().trim());
                if (number < 1) return;
                String said = jumpToRow(number, false);
                input.announceForAccessibility(said == null ? getString(R.string.jump_none) : said);
            }
        });
        AlertDialog dlg = AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.btn_search_num)
                .setView(input)
                .setPositiveButton(R.string.btn_close, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { backToListHere(); }
                }), input);
    }

    /** After a number box closes: the list keeps the row it reached. */
    private void backToListHere() {
        if (list == null) return;
        list.requestFocus();
        List<Channel> view = tabMoved ? stagedView : mainView;
        int row = list.getSelectedItemPosition();
        if (row >= 0 && row < view.size()) announce(rowText(view.get(row), row));
    }

    /** After the search box closes: the list takes focus again and says where it stands. */
    private void backToList() {
        if (list == null) return;
        list.requestFocus();
        if (mainView.isEmpty()) { announce(getString(R.string.search_none)); return; }
        list.setSelection(0);
        announce(rowText(mainView.get(0), 0));
    }

    // --------------------------------------------------------------- adapter

    private class ChannelAdapter extends BaseAdapter {
        public int getCount() { return tabMoved ? stagedView.size() : mainView.size(); }
        public Channel getItem(int position) {
            List<Channel> src = tabMoved ? stagedView : mainView;
            if (position < 0 || position >= src.size()) return null;
            return src.get(position);
        }
        public long getItemId(int position) { Channel c = getItem(position); return c == null ? -1 : c.id; }

        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv;
            if (convertView instanceof TextView) tv = (TextView) convertView;
            else tv = (TextView) getLayoutInflater().inflate(R.layout.row_channel, parent, false);
            Channel c = getItem(position);
            if (c == null) { tv.setText(""); return tv; }
            String text = rowText(c, position);
            tv.setText(text);
            tv.setContentDescription(text);
            return tv;
        }
    }

    private String rowText(Channel c, int position) {
        StringBuilder b = new StringBuilder();
        if (tabMoved) b.append(Fmt.n(position + 1));
        else b.append(Fmt.n(store.displayNumber(c)));
        b.append(". ").append(c.name);
        b.append(SEP).append(getString(c.cas == 1 ? R.string.state_enc : R.string.state_free));
        if (c.hd == 1) b.append(SEP).append(getString(R.string.state_hd));
        if (c.lock == 1) b.append(SEP).append(getString(R.string.state_locked));
        if (c.skip == 1) b.append(SEP).append(getString(R.string.state_skipped));
        return b.toString();
    }
}
