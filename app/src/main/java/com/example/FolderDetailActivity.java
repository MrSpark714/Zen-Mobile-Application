package com.example;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.adapter.FileAttachmentAdapter;
import com.example.adapter.FolderAdapter;
import com.example.adapter.NoteAdapter;
import com.example.database.AppDatabase;
import com.example.model.FileAttachment;
import com.example.model.Note;
import com.example.model.NoteFolder;
import com.example.util.AttachmentHelper;
import com.example.util.DeleteConfirmationDialog;
import com.example.util.NotesSheetHelper;
import com.example.util.ThemeHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Folder Detail screen matching the ZEN Dark Minimalist design (code.html / screen.png):
 * - Subfolders, Pinned/Regular Notes, and SAF-linked Reference Files
 * - Dynamic relink banner with recursive OpenDocumentTree Batch Relink
 * - Filter chips (All, Notes, PDFs, Docs, Images, Texts, Needs Relink)
 * - Live search across titles, content, filenames, subjects, categories, and tags
 * - Expandable FAB (Add Subfolder, Attach File, Create Note)
 * - Multi-select AI / Share bar
 * - AI & Share Bundle bottom sheet (flat single-folder ZIP + Copy Study Brief)
 */
public class FolderDetailActivity extends AppCompatActivity implements
        FolderAdapter.OnFolderActionListener,
        NoteAdapter.OnNoteClickListener,
        NoteAdapter.OnNoteAiShareListener,
        FileAttachmentAdapter.OnAttachmentActionListener {

    public static final String EXTRA_FOLDER_ID = "extra_folder_id";
    public static final String EXTRA_FOLDER_NAME = "extra_folder_name";

    private static final String FILTER_ALL = "all";
    private static final String FILTER_NOTES = "note";
    private static final String FILTER_PDF = "pdf";
    private static final String FILTER_DOCS = "docs";
    private static final String FILTER_IMG = "img";
    private static final String FILTER_TXT = "txt";
    private static final String FILTER_RELINK = "relink";

    private AppDatabase database;
    private int folderId = -1;
    private NoteFolder currentFolder;
    private String activeFilter = FILTER_ALL;
    private String searchQuery = "";
    private boolean fabOpen = false;
    private FileAttachment pendingRelinkTarget = null;

    // Live cached lists
    private List<NoteFolder> allFolders = new ArrayList<>();
    private List<NoteFolder> subfolders = new ArrayList<>();
    private List<Note> folderNotes = new ArrayList<>();
    private List<Note> allNotes = new ArrayList<>();
    private List<FileAttachment> folderAttachments = new ArrayList<>();
    private List<FileAttachment> allAttachments = new ArrayList<>();

    // Views
    private TextView tvTitle;
    private TextView tvSubtitle;
    private LinearLayout layoutSearchBar;
    private EditText etSearch;
    private LinearLayout layoutMultiSelectBar;
    private TextView tvMultiSelectCount;
    private LinearLayout bannerRelink;
    private TextView tvBannerRelinkText;

    private TextView chipAll, chipNotes, chipPdfs, chipDocs, chipImages, chipTexts, chipRelink;

    private LinearLayout sectionSubfolders, sectionNotes, sectionAttachments, layoutEmpty;
    private TextView tvSubfoldersCount, tvNotesSectionLabel, tvPinnedCount, tvAttachmentsCount;

    private FolderAdapter subfolderAdapter;
    private NoteAdapter noteAdapter;
    private FileAttachmentAdapter attachmentAdapter;

    private View viewFabScrim;
    private LinearLayout layoutFabMenu;
    private FloatingActionButton fabAdd;

    // SAF Launchers
    private final ActivityResultLauncher<String[]> attachFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleAttachUriSelected);

    private final ActivityResultLauncher<String[]> singleRelinkLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleSingleRelinkUri);

    private final ActivityResultLauncher<Uri> batchRelinkTreeLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), this::handleBatchRelinkTree);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_folder_detail);

        folderId = getIntent().getIntExtra(EXTRA_FOLDER_ID, -1);
        if (folderId <= 0) {
            Toast.makeText(this, "Invalid folder", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        database = AppDatabase.getInstance(this);

        initViews();
        setupAdapters();
        setupListeners();
        observeData();

        String initialName = getIntent().getStringExtra(EXTRA_FOLDER_NAME);
        if (!TextUtils.isEmpty(initialName)) {
            tvTitle.setText(initialName);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (noteAdapter != null && noteAdapter.isMultiSelectMode()) {
                    noteAdapter.clearSelection();
                } else if (fabOpen) {
                    toggleFabMenu(false);
                } else if (layoutSearchBar.getVisibility() == View.VISIBLE) {
                    etSearch.setText("");
                    layoutSearchBar.setVisibility(View.GONE);
                } else {
                    finish();
                }
            }
        });
    }

    private void initViews() {
        tvTitle = findViewById(R.id.tv_folder_detail_title);
        tvSubtitle = findViewById(R.id.tv_folder_detail_subtitle);
        layoutSearchBar = findViewById(R.id.layout_folder_search_bar);
        etSearch = findViewById(R.id.et_folder_search);
        layoutMultiSelectBar = findViewById(R.id.layout_folder_multiselect_bar);
        tvMultiSelectCount = findViewById(R.id.tv_multiselect_count);
        bannerRelink = findViewById(R.id.banner_folder_relink);
        tvBannerRelinkText = findViewById(R.id.tv_banner_relink_text);

        chipAll = findViewById(R.id.chip_filter_all);
        chipNotes = findViewById(R.id.chip_filter_notes);
        chipPdfs = findViewById(R.id.chip_filter_pdfs);
        chipDocs = findViewById(R.id.chip_filter_docs);
        chipImages = findViewById(R.id.chip_filter_images);
        chipTexts = findViewById(R.id.chip_filter_texts);
        chipRelink = findViewById(R.id.chip_filter_relink);

        sectionSubfolders = findViewById(R.id.section_subfolders);
        sectionNotes = findViewById(R.id.section_folder_notes);
        sectionAttachments = findViewById(R.id.section_folder_attachments);
        layoutEmpty = findViewById(R.id.layout_folder_empty);

        tvSubfoldersCount = findViewById(R.id.tv_subfolders_count);
        tvNotesSectionLabel = findViewById(R.id.tv_notes_section_label);
        tvPinnedCount = findViewById(R.id.tv_pinned_notes_count);
        tvAttachmentsCount = findViewById(R.id.tv_attachments_section_count);

        viewFabScrim = findViewById(R.id.view_fab_scrim);
        layoutFabMenu = findViewById(R.id.layout_fab_menu);
        fabAdd = findViewById(R.id.fab_folder_add);
    }

    private void setupAdapters() {
        subfolderAdapter = new FolderAdapter(this);
        RecyclerView rvSubfolders = findViewById(R.id.rv_subfolders);
        rvSubfolders.setLayoutManager(new LinearLayoutManager(this));
        rvSubfolders.setAdapter(subfolderAdapter);

        noteAdapter = new NoteAdapter(this);
        noteAdapter.setAiShareListener(this);
        noteAdapter.setSelectionChangedListener(count -> {
            if (count > 0) {
                layoutMultiSelectBar.setVisibility(View.VISIBLE);
                tvMultiSelectCount.setText(count + (count == 1 ? " note selected" : " notes selected"));
            } else {
                layoutMultiSelectBar.setVisibility(View.GONE);
            }
        });
        RecyclerView rvNotes = findViewById(R.id.rv_folder_notes);
        rvNotes.setLayoutManager(new LinearLayoutManager(this));
        rvNotes.setAdapter(noteAdapter);

        attachmentAdapter = new FileAttachmentAdapter(this);
        RecyclerView rvAttachments = findViewById(R.id.rv_folder_attachments);
        rvAttachments.setLayoutManager(new LinearLayoutManager(this));
        rvAttachments.setAdapter(attachmentAdapter);
    }

    private void setupListeners() {
        ImageButton btnBack = findViewById(R.id.btn_folder_back);
        ImageButton btnSearch = findViewById(R.id.btn_folder_search);
        ImageButton btnAiBundle = findViewById(R.id.btn_folder_ai_bundle);
        ImageButton btnOverflow = findViewById(R.id.btn_folder_overflow);
        ImageButton btnClearSearch = findViewById(R.id.btn_clear_folder_search);
        MaterialButton btnBatchRelink = findViewById(R.id.btn_folder_batch_relink);
        MaterialButton btnMultiAi = findViewById(R.id.btn_multiselect_ai_share);
        ImageButton btnMultiClose = findViewById(R.id.btn_multiselect_close);

        btnBack.setOnClickListener(v -> finish());
        btnSearch.setOnClickListener(v -> {
            if (layoutSearchBar.getVisibility() == View.VISIBLE) {
                etSearch.setText("");
                layoutSearchBar.setVisibility(View.GONE);
            } else {
                layoutSearchBar.setVisibility(View.VISIBLE);
                etSearch.requestFocus();
            }
        });
        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        btnAiBundle.setOnClickListener(v -> openFolderBundleSheet(currentFolder));
        btnOverflow.setOnClickListener(this::showFolderOverflowMenu);

        btnBatchRelink.setOnClickListener(v -> {
            ThemeHelper.performHaptic(v);
            batchRelinkTreeLauncher.launch(null);
        });

        btnMultiClose.setOnClickListener(v -> noteAdapter.clearSelection());
        btnMultiAi.setOnClickListener(v -> shareSelectedNotes());

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                renderFolderContents();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        // Filter Chips
        chipAll.setOnClickListener(v -> selectFilter(FILTER_ALL));
        chipNotes.setOnClickListener(v -> selectFilter(FILTER_NOTES));
        chipPdfs.setOnClickListener(v -> selectFilter(FILTER_PDF));
        chipDocs.setOnClickListener(v -> selectFilter(FILTER_DOCS));
        chipImages.setOnClickListener(v -> selectFilter(FILTER_IMG));
        chipTexts.setOnClickListener(v -> selectFilter(FILTER_TXT));
        chipRelink.setOnClickListener(v -> selectFilter(FILTER_RELINK));

        // Expandable FAB
        fabAdd.setOnClickListener(v -> {
            ThemeHelper.performHaptic(v);
            toggleFabMenu(!fabOpen);
        });
        viewFabScrim.setOnClickListener(v -> toggleFabMenu(false));

        findViewById(R.id.btn_fab_add_subfolder).setOnClickListener(v -> {
            toggleFabMenu(false);
            String defaultSem = currentFolder != null ? currentFolder.getSemesterTag() : "";
            NotesSheetHelper.showCreateOrRenameFolderSheet(this, null, defaultSem, (name, sem) -> {
                NoteFolder sub = new NoteFolder(name, folderId, sem);
                AppDatabase.databaseWriteExecutor.execute(() -> database.noteFolderDao().insert(sub));
                Toast.makeText(this, "Subfolder created", Toast.LENGTH_SHORT).show();
            });
        });

        findViewById(R.id.btn_fab_attach_file).setOnClickListener(v -> {
            toggleFabMenu(false);
            attachFileLauncher.launch(AttachmentHelper.SUPPORTED_MIME_TYPES);
        });

        findViewById(R.id.btn_fab_create_note).setOnClickListener(v -> {
            toggleFabMenu(false);
            Intent intent = new Intent(this, NoteEditorActivity.class);
            intent.putExtra(NoteEditorActivity.EXTRA_FOLDER_ID, folderId);
            if (currentFolder != null) {
                intent.putExtra(NoteEditorActivity.EXTRA_DEFAULT_SUBJECT, currentFolder.getName());
            }
            startActivity(intent);
        });
    }

    private void observeData() {
        database.noteFolderDao().observeFolderById(folderId).observe(this, folder -> {
            this.currentFolder = folder;
            if (folder != null) {
                tvTitle.setText(folder.getDisplayLabel());
            }
        });

        database.noteFolderDao().getAllFolders().observe(this, list -> {
            this.allFolders = list != null ? list : new ArrayList<>();
            renderFolderContents();
        });

        database.noteFolderDao().getSubfolders(folderId).observe(this, list -> {
            this.subfolders = list != null ? list : new ArrayList<>();
            renderFolderContents();
        });

        database.noteDao().getAllNotes().observe(this, list -> {
            this.allNotes = list != null ? list : new ArrayList<>();
            renderFolderContents();
        });

        database.noteDao().getNotesByFolder(folderId).observe(this, list -> {
            this.folderNotes = list != null ? list : new ArrayList<>();
            renderFolderContents();
        });

        database.fileAttachmentDao().getAllAttachments().observe(this, list -> {
            this.allAttachments = list != null ? list : new ArrayList<>();
            renderFolderContents();
        });

        database.fileAttachmentDao().getAttachmentsByFolder(folderId).observe(this, list -> {
            this.folderAttachments = list != null ? list : new ArrayList<>();
            renderFolderContents();
        });
    }

    private void toggleFabMenu(boolean open) {
        fabOpen = open;
        layoutFabMenu.setVisibility(open ? View.VISIBLE : View.GONE);
        viewFabScrim.setVisibility(open ? View.VISIBLE : View.GONE);
        fabAdd.animate().rotation(open ? 45f : 0f).setDuration(180).start();
    }

    private void selectFilter(String filter) {
        activeFilter = filter;
        updateChipStyles();
        renderFolderContents();
    }

    private void updateChipStyles() {
        TextView[] chips = {chipAll, chipNotes, chipPdfs, chipDocs, chipImages, chipTexts, chipRelink};
        String[] keys = {FILTER_ALL, FILTER_NOTES, FILTER_PDF, FILTER_DOCS, FILTER_IMG, FILTER_TXT, FILTER_RELINK};
        int activeColor = ContextCompat.getColor(this, R.color.zen_accent);
        int inactiveColor = ContextCompat.getColor(this, R.color.zen_text_secondary);
        int warnColor = ContextCompat.getColor(this, R.color.status_warning);

        for (int i = 0; i < chips.length; i++) {
            boolean selected = keys[i].equals(activeFilter);
            chips[i].setBackgroundResource(selected ? R.drawable.bg_chip_active_lime : R.drawable.bg_chip_inactive_dark);
            if (keys[i].equals(FILTER_RELINK) && !selected) {
                chips[i].setTextColor(warnColor);
            } else {
                chips[i].setTextColor(selected ? activeColor : inactiveColor);
            }
        }
    }

    private void renderFolderContents() {
        // Build attachment count map per note for badges
        Map<Integer, Integer> noteAttCounts = new HashMap<>();
        for (FileAttachment att : allAttachments) {
            if (att.getNoteId() != null && att.getNoteId() > 0) {
                int nid = att.getNoteId();
                Integer prev = noteAttCounts.get(nid);
                noteAttCounts.put(nid, prev == null ? 1 : prev + 1);
            }
        }
        noteAdapter.setAttachmentCounts(noteAttCounts);

        // Build subfolder stats
        Map<Integer, FolderAdapter.FolderStats> subStats = computeFolderStatsMap(allFolders, allNotes, allAttachments);
        subfolderAdapter.setStats(subStats);

        // Compute counts for header & chips (folder-direct items)
        int noteCount = folderNotes.size();
        int pdfCount = 0, docCount = 0, imgCount = 0, txtCount = 0, unlinkedCount = 0;
        long totalBytes = 0L;
        for (FileAttachment att : folderAttachments) {
            totalBytes += att.getSizeBytes();
            if (att.isNeedsRelink()) unlinkedCount++;
            if (FileAttachment.EXT_PDF.equals(att.getExtension())) pdfCount++;
            else if (att.isDocFamily()) docCount++;
            else if (FileAttachment.EXT_IMG.equals(att.getExtension())) imgCount++;
            else if (FileAttachment.EXT_TXT.equals(att.getExtension())) txtCount++;
        }

        int attCount = folderAttachments.size();
        String subText = noteCount + (noteCount == 1 ? " Note" : " Notes")
                + " • " + attCount + (attCount == 1 ? " Attachment" : " Attachments");
        if (totalBytes > 0) {
            subText += " (" + AttachmentHelper.formatBytes(totalBytes) + ")";
        }
        tvSubtitle.setText(subText);

        // Relink banner
        if (unlinkedCount > 0) {
            bannerRelink.setVisibility(View.VISIBLE);
            tvBannerRelinkText.setText("⚠ " + unlinkedCount
                    + (unlinkedCount == 1 ? " file needs relinking" : " files need relinking")
                    + " (tap to fix)");
            chipRelink.setVisibility(View.VISIBLE);
            chipRelink.setText("Needs Relink (" + unlinkedCount + ")");
        } else {
            bannerRelink.setVisibility(View.GONE);
            chipRelink.setVisibility(View.GONE);
            if (FILTER_RELINK.equals(activeFilter)) {
                activeFilter = FILTER_ALL;
            }
        }

        chipAll.setText("All (" + (noteCount + attCount + subfolders.size()) + ")");
        chipNotes.setText("Notes (" + noteCount + ")");
        chipPdfs.setText("PDFs (" + pdfCount + ")");
        chipDocs.setText("Docs (" + docCount + ")");
        chipImages.setText("Images (" + imgCount + ")");
        chipTexts.setText("Texts (" + txtCount + ")");
        updateChipStyles();

        String q = searchQuery.toLowerCase(Locale.ROOT);

        // Filter subfolders
        List<NoteFolder> filteredSubs = new ArrayList<>();
        if (FILTER_ALL.equals(activeFilter)) {
            for (NoteFolder sf : subfolders) {
                if (q.isEmpty() || sf.getDisplayLabel().toLowerCase(Locale.ROOT).contains(q)) {
                    filteredSubs.add(sf);
                }
            }
        }

        // Filter notes
        List<Note> filteredNotes = new ArrayList<>();
        int pinnedInView = 0;
        if (FILTER_ALL.equals(activeFilter) || FILTER_NOTES.equals(activeFilter)) {
            for (Note n : folderNotes) {
                if (matchesNoteQuery(n, q)) {
                    filteredNotes.add(n);
                    if (n.isImportant()) pinnedInView++;
                }
            }
        }

        // Filter attachments
        List<FileAttachment> filteredAtts = new ArrayList<>();
        if (!FILTER_NOTES.equals(activeFilter)) {
            for (FileAttachment att : folderAttachments) {
                if (matchesAttachmentFilter(att, activeFilter) && matchesAttachmentQuery(att, q)) {
                    filteredAtts.add(att);
                }
            }
        }

        // Bind sections
        if (!filteredSubs.isEmpty()) {
            sectionSubfolders.setVisibility(View.VISIBLE);
            tvSubfoldersCount.setText(filteredSubs.size() + (filteredSubs.size() == 1 ? " folder" : " folders"));
            subfolderAdapter.setFolders(filteredSubs);
        } else {
            sectionSubfolders.setVisibility(View.GONE);
        }

        if (!filteredNotes.isEmpty()) {
            sectionNotes.setVisibility(View.VISIBLE);
            tvNotesSectionLabel.setText(pinnedInView > 0 ? "PINNED & NOTES" : "NOTES");
            tvPinnedCount.setText(pinnedInView > 0 ? pinnedInView + " pinned" : filteredNotes.size() + " items");
            noteAdapter.setNotes(filteredNotes);
        } else {
            sectionNotes.setVisibility(View.GONE);
        }

        if (!filteredAtts.isEmpty()) {
            sectionAttachments.setVisibility(View.VISIBLE);
            tvAttachmentsCount.setText(filteredAtts.size() + (filteredAtts.size() == 1 ? " item" : " items"));
            attachmentAdapter.setAttachments(filteredAtts);
        } else {
            sectionAttachments.setVisibility(View.GONE);
        }

        boolean empty = filteredSubs.isEmpty() && filteredNotes.isEmpty() && filteredAtts.isEmpty();
        layoutEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private static boolean matchesNoteQuery(Note n, String q) {
        if (q.isEmpty()) return true;
        return (n.getTitle() != null && n.getTitle().toLowerCase(Locale.ROOT).contains(q))
                || (n.getContent() != null && n.getContent().toLowerCase(Locale.ROOT).contains(q))
                || n.getSubject().toLowerCase(Locale.ROOT).contains(q)
                || n.getCategory().toLowerCase(Locale.ROOT).contains(q);
    }

    private static boolean matchesAttachmentFilter(FileAttachment att, String filter) {
        if (FILTER_ALL.equals(filter)) return true;
        if (FILTER_RELINK.equals(filter)) return att.isNeedsRelink();
        if (FILTER_PDF.equals(filter)) return FileAttachment.EXT_PDF.equals(att.getExtension());
        if (FILTER_DOCS.equals(filter)) return att.isDocFamily();
        if (FILTER_IMG.equals(filter)) return FileAttachment.EXT_IMG.equals(att.getExtension());
        if (FILTER_TXT.equals(filter)) return FileAttachment.EXT_TXT.equals(att.getExtension());
        return true;
    }

    private static boolean matchesAttachmentQuery(FileAttachment att, String q) {
        if (q.isEmpty()) return true;
        return att.getDisplayName().toLowerCase(Locale.ROOT).contains(q)
                || att.getSubject().toLowerCase(Locale.ROOT).contains(q)
                || att.getCategory().toLowerCase(Locale.ROOT).contains(q)
                || att.getTopicTags().toLowerCase(Locale.ROOT).contains(q);
    }

    public static Map<Integer, FolderAdapter.FolderStats> computeFolderStatsMap(
            List<NoteFolder> folders,
            List<Note> notes,
            List<FileAttachment> attachments
    ) {
        Map<Integer, int[]> counts = new HashMap<>(); // [notes, atts, unlinked]
        Map<Integer, Long> bytes = new HashMap<>();
        for (NoteFolder f : folders) {
            counts.put(f.getId(), new int[]{0, 0, 0});
            bytes.put(f.getId(), 0L);
        }
        for (Note n : notes) {
            if (n.getFolderId() != null && counts.containsKey(n.getFolderId())) {
                counts.get(n.getFolderId())[0]++;
            }
        }
        for (FileAttachment a : attachments) {
            if (a.getFolderId() != null && counts.containsKey(a.getFolderId())) {
                int[] arr = counts.get(a.getFolderId());
                arr[1]++;
                if (a.isNeedsRelink()) arr[2]++;
                long prev = bytes.containsKey(a.getFolderId()) ? bytes.get(a.getFolderId()) : 0L;
                bytes.put(a.getFolderId(), prev + a.getSizeBytes());
            }
        }
        Map<Integer, FolderAdapter.FolderStats> result = new HashMap<>();
        for (Map.Entry<Integer, int[]> e : counts.entrySet()) {
            int[] arr = e.getValue();
            long b = bytes.containsKey(e.getKey()) ? bytes.get(e.getKey()) : 0L;
            result.put(e.getKey(), new FolderAdapter.FolderStats(arr[0], arr[1], b, arr[2]));
        }
        return result;
    }

    // =========================================================================
    // SAF Attach & Relink Flows
    // =========================================================================

    private void handleAttachUriSelected(Uri uri) {
        if (uri == null) return;
        AttachmentHelper.takePersistableReadPermission(this, uri);
        AttachmentHelper.AttachmentMetadata meta = AttachmentHelper.queryMetadata(this, uri);

        String uriString = uri.toString();
        String normalized = FileAttachment.normalizeUriString(uriString);
        String scopeKey = FileAttachment.buildScopeKey(null, folderId);

        AppDatabase.databaseWriteExecutor.execute(() -> {
            int dupCount = database.fileAttachmentDao().countByScopeAndUri(scopeKey, normalized);
            runOnUiThread(() -> {
                if (dupCount > 0) {
                    Toast.makeText(this, "This file is already linked in this folder.", Toast.LENGTH_SHORT).show();
                    return;
                }
                String defaultSubject = currentFolder != null ? currentFolder.getName() : "";
                NotesSheetHelper.showAttachmentMetadataSheet(
                        this, meta, defaultSubject, "Reference",
                        (subject, category, tags) -> {
                            FileAttachment att = new FileAttachment(
                                    null,
                                    folderId,
                                    uriString,
                                    meta.displayName,
                                    meta.mimeType,
                                    meta.extension,
                                    meta.sizeBytes,
                                    subject,
                                    category,
                                    tags
                            );
                            AppDatabase.databaseWriteExecutor.execute(() -> {
                                try {
                                    database.fileAttachmentDao().insert(att);
                                    runOnUiThread(() -> Toast.makeText(this, "File linked (no copy made)", Toast.LENGTH_SHORT).show());
                                } catch (Exception e) {
                                    runOnUiThread(() -> Toast.makeText(this, "Already linked in this folder.", Toast.LENGTH_SHORT).show());
                                }
                            });
                        }
                );
            });
        });
    }

    private void handleSingleRelinkUri(Uri uri) {
        FileAttachment target = pendingRelinkTarget;
        pendingRelinkTarget = null;
        if (uri == null || target == null) return;

        AttachmentHelper.takePersistableReadPermission(this, uri);
        AttachmentHelper.AttachmentMetadata meta = AttachmentHelper.queryMetadata(this, uri);
        String uriStr = uri.toString();
        String normalized = FileAttachment.normalizeUriString(uriStr);

        AppDatabase.databaseWriteExecutor.execute(() -> {
            database.fileAttachmentDao().relinkAttachment(
                    target.getId(),
                    uriStr,
                    normalized,
                    meta.sizeBytes > 0 ? meta.sizeBytes : target.getSizeBytes(),
                    meta.mimeType
            );
            runOnUiThread(() -> Toast.makeText(this, "Relinked " + target.getDisplayName(), Toast.LENGTH_SHORT).show());
        });
    }

    private void handleBatchRelinkTree(Uri treeUri) {
        if (treeUri == null) return;
        Toast.makeText(this, "Scanning folder to relink missing files...", Toast.LENGTH_SHORT).show();
        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<FileAttachment> unlinked = new ArrayList<>();
            for (FileAttachment a : folderAttachments) {
                if (a.isNeedsRelink()) unlinked.add(a);
            }
            AttachmentHelper.RelinkResult res = AttachmentHelper.batchRelinkFromTree(this, treeUri, unlinked);
            runOnUiThread(() -> Toast.makeText(
                    this,
                    "Relinked " + res.relinkedCount + " file(s)"
                            + (res.stillMissingCount > 0 ? " • " + res.stillMissingCount + " still missing" : ""),
                    Toast.LENGTH_LONG
            ).show());
        });
    }

    // =========================================================================
    // Sharing & AI Briefs
    // =========================================================================

    private void openFolderBundleSheet(NoteFolder targetFolder) {
        if (targetFolder == null) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<Integer> subtreeIds = collectSubtreeFolderIds(targetFolder.getId());
            List<Note> notes = database.noteDao().getNotesByFoldersSync(subtreeIds);
            List<FileAttachment> atts = database.fileAttachmentDao().getAttachmentsForFoldersSync(subtreeIds);
            runOnUiThread(() -> NotesSheetHelper.showAiShareBundleSheet(
                    this,
                    "Share Semester Folder",
                    targetFolder.getDisplayLabel(),
                    targetFolder,
                    notes,
                    atts
            ));
        });
    }

    private List<Integer> collectSubtreeFolderIds(int rootId) {
        List<Integer> ids = new ArrayList<>();
        Deque<Integer> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            int cur = queue.poll();
            ids.add(cur);
            List<NoteFolder> children = database.noteFolderDao().getSubfoldersSync(cur);
            for (NoteFolder c : children) {
                queue.add(c.getId());
            }
        }
        return ids;
    }

    private void shareSelectedNotes() {
        List<Note> selected = noteAdapter.getSelectedNotes();
        if (selected.isEmpty()) return;
        List<Integer> noteIds = new ArrayList<>();
        for (Note n : selected) noteIds.add(n.getId());
        noteAdapter.clearSelection();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<FileAttachment> atts = database.fileAttachmentDao().getAttachmentsForNotesSync(noteIds);
            String title = selected.size() == 1
                    ? (!TextUtils.isEmpty(selected.get(0).getTitle()) ? selected.get(0).getTitle() : "Selected Note")
                    : selected.size() + " Selected Notes";
            runOnUiThread(() -> NotesSheetHelper.showAiShareBundleSheet(
                    this,
                    "Share Selected Notes",
                    title,
                    currentFolder,
                    selected,
                    atts
            ));
        });
    }

    private void showFolderOverflowMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Rename Folder");
        menu.getMenu().add(0, 2, 1, "Share Flat ZIP / AI Brief");
        menu.getMenu().add(0, 3, 2, "Batch Relink Missing Files");
        menu.getMenu().add(0, 4, 3, "Delete Folder (Unlink Only)");
        menu.setOnMenuItemClickListener(item -> {
            if (currentFolder == null) return false;
            switch (item.getItemId()) {
                case 1:
                    NotesSheetHelper.showCreateOrRenameFolderSheet(this, currentFolder, null, (name, sem) -> {
                        currentFolder.setName(name);
                        currentFolder.setSemesterTag(sem);
                        AppDatabase.databaseWriteExecutor.execute(() -> database.noteFolderDao().update(currentFolder));
                    });
                    return true;
                case 2:
                    openFolderBundleSheet(currentFolder);
                    return true;
                case 3:
                    batchRelinkTreeLauncher.launch(null);
                    return true;
                case 4:
                    confirmDeleteFolderUnlinkOnly(currentFolder, true);
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void confirmDeleteFolderUnlinkOnly(@NonNull NoteFolder folder, boolean finishOnDelete) {
        DeleteConfirmationDialog.show(
                this,
                "Delete Folder?",
                "This removes the folder and unlinks its file references from ZEN. Your original PDFs, Docs, and images on device storage will NEVER be deleted.",
                folder.getDisplayLabel(),
                "Unlink Only",
                R.drawable.bg_pill_surface_outline,
                ContextCompat.getColor(this, R.color.zen_text_secondary),
                "Original files stay untouched",
                null,
                "Delete Folder",
                () -> AppDatabase.databaseWriteExecutor.execute(() -> {
                    List<Integer> ids = collectSubtreeFolderIds(folder.getId());
                    for (int fid : ids) {
                        database.fileAttachmentDao().deleteByFolderId(fid);
                        database.noteDao().deleteByFolderId(fid);
                        database.noteFolderDao().deleteById(fid);
                    }
                    runOnUiThread(() -> {
                        Toast.makeText(this, "Folder removed (original files untouched)", Toast.LENGTH_SHORT).show();
                        if (finishOnDelete) finish();
                    });
                })
        );
    }

    // =========================================================================
    // Adapter Callbacks
    // =========================================================================

    @Override
    public void onFolderClick(NoteFolder folder) {
        Intent intent = new Intent(this, FolderDetailActivity.class);
        intent.putExtra(EXTRA_FOLDER_ID, folder.getId());
        intent.putExtra(EXTRA_FOLDER_NAME, folder.getDisplayLabel());
        startActivity(intent);
    }

    @Override
    public void onFolderAiShare(NoteFolder folder) {
        openFolderBundleSheet(folder);
    }

    @Override
    public void onFolderMoreClick(NoteFolder folder, View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Rename");
        menu.getMenu().add(0, 2, 1, "Share ZIP / AI Brief");
        menu.getMenu().add(0, 3, 2, "Delete (Unlink Only)");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                NotesSheetHelper.showCreateOrRenameFolderSheet(this, folder, null, (name, sem) -> {
                    folder.setName(name);
                    folder.setSemesterTag(sem);
                    AppDatabase.databaseWriteExecutor.execute(() -> database.noteFolderDao().update(folder));
                });
                return true;
            } else if (item.getItemId() == 2) {
                openFolderBundleSheet(folder);
                return true;
            } else if (item.getItemId() == 3) {
                confirmDeleteFolderUnlinkOnly(folder, false);
                return true;
            }
            return false;
        });
        menu.show();
    }

    @Override
    public void onNoteClick(Note note) {
        Intent intent = new Intent(this, NoteEditorActivity.class);
        intent.putExtra(NoteEditorActivity.EXTRA_NOTE, note);
        startActivity(intent);
    }

    @Override
    public void onNoteDelete(Note note) {
        DeleteConfirmationDialog.showForNote(this, note, null, null, false, 0L, () ->
                AppDatabase.databaseWriteExecutor.execute(() -> {
                    database.fileAttachmentDao().deleteByNoteId(note.getId());
                    database.noteDao().delete(note);
                })
        );
    }

    @Override
    public void onNoteAiShare(Note note) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            List<FileAttachment> noteAtts = database.fileAttachmentDao().getAttachmentsByNoteSync(note.getId());
            List<Note> single = new ArrayList<>();
            single.add(note);
            String title = !TextUtils.isEmpty(note.getTitle()) ? note.getTitle() : "ZEN Note";
            runOnUiThread(() -> NotesSheetHelper.showAiShareBundleSheet(
                    this,
                    "Share Note & Files",
                    title,
                    currentFolder,
                    single,
                    noteAtts
            ));
        });
    }

    @Override
    public void onOpenAttachment(FileAttachment attachment) {
        AttachmentHelper.openAttachment(this, attachment, broken ->
                Toast.makeText(this, "File link broken. Tap Relink to reconnect.", Toast.LENGTH_SHORT).show()
        );
    }

    @Override
    public void onUnlinkAttachment(FileAttachment attachment) {
        DeleteConfirmationDialog.show(
                this,
                "Unlink File?",
                "This removes the reference from ZEN only. The original file on your device storage will NOT be deleted.",
                attachment.getDisplayName(),
                "Unlink Only",
                R.drawable.bg_pill_surface_outline,
                ContextCompat.getColor(this, R.color.zen_text_secondary),
                AttachmentHelper.formatBytes(attachment.getSizeBytes()),
                attachment.getExtension().toUpperCase(Locale.ROOT),
                "Unlink",
                () -> AppDatabase.databaseWriteExecutor.execute(() -> {
                    database.fileAttachmentDao().deleteById(attachment.getId());
                    runOnUiThread(() -> Toast.makeText(this, "File unlinked (original untouched)", Toast.LENGTH_SHORT).show());
                })
        );
    }

    @Override
    public void onRelinkAttachment(FileAttachment attachment) {
        pendingRelinkTarget = attachment;
        singleRelinkLauncher.launch(AttachmentHelper.SUPPORTED_MIME_TYPES);
    }
}
