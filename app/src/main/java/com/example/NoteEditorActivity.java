package com.example;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.Html;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import android.net.Uri;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.adapter.FileAttachmentAdapter;
import com.example.database.AppDatabase;
import com.example.model.FileAttachment;
import com.example.model.Note;
import com.example.util.AttachmentHelper;
import com.example.util.DeleteConfirmationDialog;
import com.example.util.NotesSheetHelper;
import com.example.util.ThemeHelper;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * NoteEditorActivity provides a minimalist yet feature-rich writing environment.
 *
 * Implements:
 * - Real-time Bold toggle: When Bold is toggled ON, all newly typed characters are bold.
 * - Real-time Color toggle: When a Color is active, all newly typed characters are colored.
 * - Interactive Popup Screen for Date Picker with presets & direct insertion.
 * - Important / Star Tagging & Note Export/Sharing.
 */
public class NoteEditorActivity extends AppCompatActivity {

    public static final String EXTRA_NOTE = "extra_note";
    public static final String EXTRA_NOTE_ID = "extra_note_id";
    public static final String EXTRA_FOLDER_ID = "extra_folder_id";
    public static final String EXTRA_DEFAULT_SUBJECT = "extra_default_subject";

    // UI View references
    private EditText etTitle;
    private EditText etBody;
    private TextView tvDate;
    private TextView tvWordCount;
    private TextView tvEditorTitle;
    private ImageButton btnBack;
    private ImageButton btnDelete;
    private ImageButton btnToggleImportant;
    private ImageButton btnShareNote;
    private MaterialButton btnSave;

    // Formatting Toolbar
    private LinearLayout btnFormatBold;
    private ImageView ivBoldIcon;
    private TextView tvBoldLabel;

    private LinearLayout btnFormatColor;
    private ImageView ivColorIcon;
    private TextView tvColorLabel;

    private LinearLayout btnInsertDate;
    private LinearLayout btnAttachFile;
    private LinearLayout colorPickerStrip;
    private EditText etSubject;
    private EditText etCategory;
    private LinearLayout sectionAttachments;
    private TextView tvAttachmentCount;
    private RecyclerView rvAttachments;
    private FileAttachmentAdapter attachmentAdapter;

    // Target Date Badge
    private LinearLayout layoutTargetDateBadge;
    private TextView tvAttachedDate;
    private ImageView btnRemoveDate;

    // Formatting State
    private boolean isBoldActive = false;
    private String activeColorHex = ""; // empty means default text color
    private boolean isFormattingTextWatcher = false;

    // Last typed range tracked for real-time span styling
    private int lastTypedStart = 0;
    private int lastTypedCount = 0;

    // Database & Note State
    private AppDatabase database;
    private Note existingNote;
    private int noteId = -1;
    private Integer folderId = null;
    private boolean isImportant = false;
    private String noteThemeColorHex = "";
    private String attachedTargetDate = "";
    private List<FileAttachment> currentNoteAttachments = new ArrayList<>();
    private FileAttachment pendingRelinkTarget = null;

    private final ActivityResultLauncher<String[]> attachFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleAttachUriSelected);

    private final ActivityResultLauncher<String[]> relinkFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::handleSingleRelinkUri);

    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault());
    private final SimpleDateFormat popupDateFormat = new SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_note_editor);

        database = AppDatabase.getInstance(this);

        initViews();
        checkIntentData();
        setupListeners();
        setupFormattingToolbar();
        setupTextWatchers();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                saveNoteAndFinish();
            }
        });
    }

    private void initViews() {
        etTitle = findViewById(R.id.et_note_title);
        etBody = findViewById(R.id.et_note_body);
        tvDate = findViewById(R.id.tv_editor_date);
        tvWordCount = findViewById(R.id.tv_word_count);
        tvEditorTitle = findViewById(R.id.tv_editor_title);
        btnBack = findViewById(R.id.btn_back);
        btnDelete = findViewById(R.id.btn_delete_editor_note);
        btnToggleImportant = findViewById(R.id.btn_toggle_important);
        btnShareNote = findViewById(R.id.btn_share_note);
        btnSave = findViewById(R.id.btn_save_note);
        ThemeHelper.applyAccentToPrimaryButton(btnSave, ThemeHelper.getAccentColor(this));

        btnFormatBold = findViewById(R.id.btn_format_bold);
        ivBoldIcon = (ImageView) btnFormatBold.getChildAt(0);
        tvBoldLabel = (TextView) btnFormatBold.getChildAt(1);

        btnFormatColor = findViewById(R.id.btn_format_color);
        ivColorIcon = (ImageView) btnFormatColor.getChildAt(0);
        tvColorLabel = (TextView) btnFormatColor.getChildAt(1);

        btnInsertDate = findViewById(R.id.btn_insert_date);
        btnAttachFile = findViewById(R.id.btn_attach_file);
        colorPickerStrip = findViewById(R.id.color_picker_strip);
        etSubject = findViewById(R.id.et_note_subject);
        etCategory = findViewById(R.id.et_note_category);
        sectionAttachments = findViewById(R.id.section_editor_attachments);
        tvAttachmentCount = findViewById(R.id.tv_editor_attachment_count);
        rvAttachments = findViewById(R.id.rv_editor_attachments);

        attachmentAdapter = new FileAttachmentAdapter(new FileAttachmentAdapter.OnAttachmentActionListener() {
            @Override
            public void onOpenAttachment(FileAttachment attachment) {
                AttachmentHelper.openAttachment(NoteEditorActivity.this, attachment, broken ->
                        Toast.makeText(NoteEditorActivity.this, "File link broken. Tap Relink to fix.", Toast.LENGTH_SHORT).show()
                );
            }

            @Override
            public void onUnlinkAttachment(FileAttachment attachment) {
                DeleteConfirmationDialog.show(
                        NoteEditorActivity.this,
                        "Unlink File?",
                        "This removes the reference from ZEN only. Your original file on device storage will NOT be deleted.",
                        attachment.getDisplayName(),
                        "Unlink Only",
                        R.drawable.bg_pill_surface_outline,
                        ContextCompat.getColor(NoteEditorActivity.this, R.color.zen_text_secondary),
                        AttachmentHelper.formatBytes(attachment.getSizeBytes()),
                        attachment.getExtension().toUpperCase(Locale.ROOT),
                        "Unlink",
                        () -> AppDatabase.databaseWriteExecutor.execute(() -> {
                            database.fileAttachmentDao().deleteById(attachment.getId());
                            runOnUiThread(() -> Toast.makeText(NoteEditorActivity.this, "File unlinked", Toast.LENGTH_SHORT).show());
                        })
                );
            }

            @Override
            public void onRelinkAttachment(FileAttachment attachment) {
                pendingRelinkTarget = attachment;
                relinkFileLauncher.launch(AttachmentHelper.SUPPORTED_MIME_TYPES);
            }
        });
        if (rvAttachments != null) {
            rvAttachments.setLayoutManager(new LinearLayoutManager(this));
            rvAttachments.setAdapter(attachmentAdapter);
        }

        layoutTargetDateBadge = findViewById(R.id.layout_target_date_badge);
        tvAttachedDate = findViewById(R.id.tv_attached_date);
        btnRemoveDate = findViewById(R.id.btn_remove_date);
    }

    private void checkIntentData() {
        Intent intent = getIntent();
        if (intent != null && intent.hasExtra(EXTRA_FOLDER_ID)) {
            int fid = intent.getIntExtra(EXTRA_FOLDER_ID, -1);
            folderId = fid > 0 ? fid : null;
        }
        if (intent != null && intent.hasExtra(EXTRA_NOTE)) {
            existingNote = (Note) intent.getSerializableExtra(EXTRA_NOTE);
            if (existingNote != null) {
                noteId = existingNote.getId();
                folderId = existingNote.getFolderId();
                etTitle.setText(existingNote.getTitle());
                if (etSubject != null) etSubject.setText(existingNote.getSubject());
                if (etCategory != null) etCategory.setText(existingNote.getCategory());

                // Parse rich HTML or plain text into Spannable
                String content = existingNote.getContent();
                if (content != null && (content.contains("<") && content.contains(">"))) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        etBody.setText(Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT));
                    } else {
                        etBody.setText(Html.fromHtml(content));
                    }
                } else {
                    etBody.setText(content != null ? content : "");
                }

                isImportant = existingNote.isImportant();
                noteThemeColorHex = existingNote.getColorHex() != null ? existingNote.getColorHex() : "";
                attachedTargetDate = existingNote.getTargetDate() != null ? existingNote.getTargetDate() : "";

                tvEditorTitle.setText("EDIT NOTE");
                btnDelete.setVisibility(View.VISIBLE);

                if (existingNote.getTimestamp() > 0) {
                    tvDate.setText("Edited: " + dateFormat.format(new Date(existingNote.getTimestamp())));
                }
                updateImportantUI();
                updateDateBadgeUI();
                updateCounters();
                observeNoteAttachments(noteId);
                return;
            }
        }

        // New Note Mode
        if (intent != null && intent.hasExtra(EXTRA_DEFAULT_SUBJECT) && etSubject != null) {
            etSubject.setText(intent.getStringExtra(EXTRA_DEFAULT_SUBJECT));
        }
        tvEditorTitle.setText("NEW NOTE");
        btnDelete.setVisibility(View.GONE);
        tvDate.setText("Created: " + dateFormat.format(new Date()));
        updateImportantUI();
        updateDateBadgeUI();
        updateCounters();
    }

    private void observeNoteAttachments(int targetNoteId) {
        if (targetNoteId <= 0) return;
        database.fileAttachmentDao().getAttachmentsByNote(targetNoteId).observe(this, list -> {
            currentNoteAttachments = list != null ? list : new ArrayList<>();
            if (sectionAttachments != null) {
                sectionAttachments.setVisibility(currentNoteAttachments.isEmpty() ? View.GONE : View.VISIBLE);
            }
            if (tvAttachmentCount != null) {
                int c = currentNoteAttachments.size();
                tvAttachmentCount.setText(c + (c == 1 ? " file" : " files"));
            }
            if (attachmentAdapter != null) {
                attachmentAdapter.setAttachments(currentNoteAttachments);
            }
        });
    }

    private void setupListeners() {
        btnBack.setOnClickListener(v -> saveNoteAndFinish());
        btnSave.setOnClickListener(v -> saveNoteAndFinish());
        btnDelete.setOnClickListener(v -> showDeleteConfirmationDialog());

        // Toggle Important Tag
        btnToggleImportant.setOnClickListener(v -> {
            isImportant = !isImportant;
            updateImportantUI();
            String msg = isImportant ? "Marked as Important ⭐" : "Removed from Important";
            Toast.makeText(NoteEditorActivity.this, msg, Toast.LENGTH_SHORT).show();
        });

        // Share / Export Note
        btnShareNote.setOnClickListener(v -> shareCurrentNote());

        // Remove Attached Date
        btnRemoveDate.setOnClickListener(v -> {
            attachedTargetDate = "";
            updateDateBadgeUI();
            Toast.makeText(NoteEditorActivity.this, "Date removed", Toast.LENGTH_SHORT).show();
        });
    }

    private void updateImportantUI() {
        int accentColor = ThemeHelper.getAccentColor(this);
        if (isImportant) {
            btnToggleImportant.setImageResource(R.drawable.ic_star_filled);
            btnToggleImportant.setColorFilter(accentColor);
        } else {
            btnToggleImportant.setImageResource(R.drawable.ic_star_outline);
            btnToggleImportant.setColorFilter(ContextCompat.getColor(this, R.color.zen_text_secondary));
        }
    }

    private void updateDateBadgeUI() {
        if (!TextUtils.isEmpty(attachedTargetDate)) {
            layoutTargetDateBadge.setVisibility(View.VISIBLE);
            tvAttachedDate.setText("📅 " + attachedTargetDate);
        } else {
            layoutTargetDateBadge.setVisibility(View.GONE);
        }
    }

    private void setupFormattingToolbar() {
        // Toggle Bold Mode
        btnFormatBold.setOnClickListener(v -> toggleBoldMode());

        // Toggle Color Bar
        btnFormatColor.setOnClickListener(v -> {
            if (colorPickerStrip.getVisibility() == View.VISIBLE) {
                colorPickerStrip.setVisibility(View.GONE);
            } else {
                colorPickerStrip.setVisibility(View.VISIBLE);
            }
        });

        // Date Picker Tool (Popup Screen)
        btnInsertDate.setOnClickListener(v -> showPopupDatePickerDialog());

        // Attach File Tool (SAF OpenDocument)
        if (btnAttachFile != null) {
            btnAttachFile.setOnClickListener(v -> attachFileLauncher.launch(AttachmentHelper.SUPPORTED_MIME_TYPES));
        }

        // Setup Color Chips (Daylight AA-contrast hues)
        setupColorChip(R.id.color_mint, "#16A34A");
        setupColorChip(R.id.color_gold, "#B45309");
        setupColorChip(R.id.color_coral, "#DC2626");
        setupColorChip(R.id.color_blue, "#0284C7");
        setupColorChip(R.id.color_lavender, "#7E22CE");
        setupColorChip(R.id.color_white, "#52525B");
    }

    private void setupColorChip(int viewId, String hexColor) {
        View chip = findViewById(viewId);
        if (chip != null) {
            chip.setOnClickListener(v -> selectTextColor(hexColor));
        }
    }

    /**
     * Toggles Bold state for newly typed text, and applies/removes bold on any active selection.
     */
    private void toggleBoldMode() {
        int start = etBody.getSelectionStart();
        int end = etBody.getSelectionEnd();
        Editable editable = etBody.getText();

        if (start >= 0 && end >= 0 && start != end) {
            // Apply or toggle bold to selected text
            int selStart = Math.min(start, end);
            int selEnd = Math.max(start, end);

            StyleSpan[] spans = editable.getSpans(selStart, selEnd, StyleSpan.class);
            boolean alreadyBold = false;
            for (StyleSpan span : spans) {
                if (span.getStyle() == Typeface.BOLD) {
                    editable.removeSpan(span);
                    alreadyBold = true;
                }
            }

            if (!alreadyBold) {
                editable.setSpan(new StyleSpan(Typeface.BOLD), selStart, selEnd, Spannable.SPAN_EXCLUSIVE_INCLUSIVE);
                isBoldActive = true;
            } else {
                isBoldActive = false;
            }
        } else {
            // Toggle typing state
            isBoldActive = !isBoldActive;
        }

        updateBoldButtonUI();
        String status = isBoldActive ? "Bold ON (typing is bold)" : "Bold OFF";
        Toast.makeText(this, status, Toast.LENGTH_SHORT).show();
    }

    private void updateBoldButtonUI() {
        int accentColor = ThemeHelper.getAccentColor(this);
        if (isBoldActive) {
            btnFormatBold.setBackgroundResource(R.drawable.bg_format_btn_active);
            ivBoldIcon.setColorFilter(accentColor);
            tvBoldLabel.setTextColor(accentColor);
        } else {
            btnFormatBold.setBackgroundResource(R.drawable.bg_format_btn);
            ivBoldIcon.setColorFilter(ContextCompat.getColor(this, R.color.zen_text_primary));
            tvBoldLabel.setTextColor(ContextCompat.getColor(this, R.color.zen_text_primary));
        }
    }

    /**
     * Selects text color for typing and applies it to active selection.
     */
    private void selectTextColor(String hexColor) {
        if (hexColor.equalsIgnoreCase(activeColorHex)) {
            // If tapped again, reset to default text color
            activeColorHex = "";
            updateColorButtonUI();
            Toast.makeText(this, "Color reset to default", Toast.LENGTH_SHORT).show();
            colorPickerStrip.setVisibility(View.GONE);
            return;
        }

        activeColorHex = hexColor;
        noteThemeColorHex = hexColor;
        int color = Color.parseColor(hexColor);

        int start = etBody.getSelectionStart();
        int end = etBody.getSelectionEnd();
        Editable editable = etBody.getText();

        if (start >= 0 && end >= 0 && start != end) {
            int selStart = Math.min(start, end);
            int selEnd = Math.max(start, end);

            // Remove existing color spans on selection
            ForegroundColorSpan[] spans = editable.getSpans(selStart, selEnd, ForegroundColorSpan.class);
            for (ForegroundColorSpan span : spans) {
                editable.removeSpan(span);
            }

            editable.setSpan(new ForegroundColorSpan(color), selStart, selEnd, Spannable.SPAN_EXCLUSIVE_INCLUSIVE);
            Toast.makeText(this, "Selected text colored", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Color ON (typing in this color)", Toast.LENGTH_SHORT).show();
        }

        updateColorButtonUI();
        colorPickerStrip.setVisibility(View.GONE);
    }

    private void updateColorButtonUI() {
        if (!TextUtils.isEmpty(activeColorHex)) {
            btnFormatColor.setBackgroundResource(R.drawable.bg_format_btn_active);
            int parsedColor = Color.parseColor(activeColorHex);
            ivColorIcon.setColorFilter(parsedColor);
            tvColorLabel.setTextColor(parsedColor);
        } else {
            btnFormatColor.setBackgroundResource(R.drawable.bg_format_btn);
            ivColorIcon.setColorFilter(ContextCompat.getColor(this, R.color.zen_accent));
            tvColorLabel.setTextColor(ContextCompat.getColor(this, R.color.zen_text_primary));
        }
    }

    /**
     * Displays the ZEN dark monthly calendar pop-up dialog for inserting/attaching a date.
     */
    private void showPopupDatePickerDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_popup_date_picker);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.48f);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                    window.getAttributes().setBlurBehindRadius(20);
                } catch (Exception ignored) {
                }
            }
        }

        TextView tvPreview = dialog.findViewById(R.id.tv_popup_selected_preview);
        View btnClose = dialog.findViewById(R.id.btn_close_date_popup);
        ImageButton btnPrevMonth = dialog.findViewById(R.id.btn_calendar_prev_month);
        ImageButton btnNextMonth = dialog.findViewById(R.id.btn_calendar_next_month);
        TextView tvMonthYear = dialog.findViewById(R.id.tv_calendar_month_year);
        LinearLayout calendarRowsContainer = dialog.findViewById(R.id.container_calendar_rows);

        TextView presetToday = dialog.findViewById(R.id.preset_today);
        TextView presetTomorrow = dialog.findViewById(R.id.preset_tomorrow);
        TextView presetIn3Days = dialog.findViewById(R.id.preset_in_3_days);
        TextView presetNextWeek = dialog.findViewById(R.id.preset_next_week);

        TextView optInsertText = dialog.findViewById(R.id.opt_insert_text);
        TextView optAttachBadge = dialog.findViewById(R.id.opt_attach_badge);
        TextView optBoth = dialog.findViewById(R.id.opt_both);

        MaterialButton btnCancel = dialog.findViewById(R.id.btn_popup_cancel);
        MaterialButton btnApply = dialog.findViewById(R.id.btn_popup_apply);

        int accentColor = ThemeHelper.getAccentColor(this);
        ThemeHelper.applyAccentToPrimaryButton(btnApply, accentColor);
        tvPreview.setTextColor(accentColor);

        final Calendar todayCal = Calendar.getInstance();
        final Calendar selectedCal = Calendar.getInstance();
        final Calendar displayedMonthCal = Calendar.getInstance();
        displayedMonthCal.set(Calendar.DAY_OF_MONTH, 1);

        final int[] actionChoice = {0}; // 0: In Text, 1: As Badge, 2: Both
        final SimpleDateFormat monthYearFormat = new SimpleDateFormat("MMMM yyyy", Locale.getDefault());

        TextView[] presets = {presetToday, presetTomorrow, presetIn3Days, presetNextWeek};
        int[] presetDayOffsets = {0, 1, 3, 7};

        java.util.function.BiConsumer<TextView, Boolean> applyPillStyle = (pill, selected) -> {
            if (pill == null) return;
            if (selected) {
                pill.setBackgroundResource(R.drawable.bg_pill_lime_solid);
                pill.setTextColor(ContextCompat.getColor(NoteEditorActivity.this, R.color.zen_on_accent));
            } else {
                pill.setBackgroundResource(R.drawable.bg_pill_surface_outline);
                pill.setTextColor(ContextCompat.getColor(NoteEditorActivity.this, R.color.zen_text_secondary));
            }
        };

        Runnable syncPresetHighlight = () -> {
            for (int i = 0; i < presets.length; i++) {
                Calendar target = (Calendar) todayCal.clone();
                target.add(Calendar.DAY_OF_YEAR, presetDayOffsets[i]);
                boolean match = isSameDay(selectedCal, target);
                applyPillStyle.accept(presets[i], match);
            }
        };

        final Runnable[] renderCalendarHolder = new Runnable[1];
        renderCalendarHolder[0] = () -> {
            tvPreview.setText(popupDateFormat.format(selectedCal.getTime()));
            tvMonthYear.setText(monthYearFormat.format(displayedMonthCal.getTime()));
            syncPresetHighlight.run();

            calendarRowsContainer.removeAllViews();

            Calendar gridCal = (Calendar) displayedMonthCal.clone();
            gridCal.set(Calendar.DAY_OF_MONTH, 1);
            int firstDayOffset = gridCal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY;
            gridCal.add(Calendar.DAY_OF_MONTH, -firstDayOffset);

            int displayedMonth = displayedMonthCal.get(Calendar.MONTH);
            int displayedYear = displayedMonthCal.get(Calendar.YEAR);

            float density = getResources().getDisplayMetrics().density;
            int cellSizePx = (int) (36 * density);
            int rowVertPadPx = (int) (2 * density);

            for (int row = 0; row < 6; row++) {
                LinearLayout rowLayout = new LinearLayout(NoteEditorActivity.this);
                rowLayout.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                ));
                rowLayout.setOrientation(LinearLayout.HORIZONTAL);
                rowLayout.setPadding(0, rowVertPadPx, 0, rowVertPadPx);

                for (int col = 0; col < 7; col++) {
                    final Calendar cellCal = (Calendar) gridCal.clone();
                    boolean inCurrentMonth = cellCal.get(Calendar.MONTH) == displayedMonth
                            && cellCal.get(Calendar.YEAR) == displayedYear;
                    boolean isSelected = isSameDay(cellCal, selectedCal);
                    boolean isToday = isSameDay(cellCal, todayCal);

                    android.widget.FrameLayout cellWrapper = new android.widget.FrameLayout(NoteEditorActivity.this);
                    LinearLayout.LayoutParams wrapperParams = new LinearLayout.LayoutParams(
                            0,
                            (int) (40 * density),
                            1f
                    );
                    cellWrapper.setLayoutParams(wrapperParams);

                    TextView dayView = new TextView(NoteEditorActivity.this);
                    android.widget.FrameLayout.LayoutParams dayParams = new android.widget.FrameLayout.LayoutParams(
                            cellSizePx,
                            cellSizePx
                    );
                    dayParams.gravity = Gravity.CENTER;
                    dayView.setLayoutParams(dayParams);
                    dayView.setGravity(Gravity.CENTER);
                    dayView.setIncludeFontPadding(false);
                    dayView.setTextSize(12.5f);
                    dayView.setFontFeatureSettings("tnum");
                    dayView.setText(String.valueOf(cellCal.get(Calendar.DAY_OF_MONTH)));

                    if (isSelected) {
                        dayView.setBackgroundResource(R.drawable.bg_calendar_day_selected);
                        dayView.setTextColor(ContextCompat.getColor(NoteEditorActivity.this, R.color.zen_on_accent));
                        dayView.setTypeface(null, Typeface.BOLD);
                    } else if (isToday) {
                        dayView.setBackgroundResource(R.drawable.bg_calendar_day_today);
                        dayView.setTextColor(ContextCompat.getColor(NoteEditorActivity.this, R.color.zen_accent));
                        dayView.setTypeface(null, Typeface.BOLD);
                    } else if (inCurrentMonth) {
                        dayView.setBackground(null);
                        dayView.setTextColor(ContextCompat.getColor(NoteEditorActivity.this, R.color.zen_text_primary));
                        dayView.setTypeface(null, Typeface.NORMAL);
                    } else {
                        dayView.setBackground(null);
                        dayView.setTextColor(Color.parseColor("#A1A1AA"));
                        dayView.setTypeface(null, Typeface.NORMAL);
                    }

                    cellWrapper.setClickable(true);
                    cellWrapper.setFocusable(true);
                    cellWrapper.setContentDescription(popupDateFormat.format(cellCal.getTime()));
                    cellWrapper.setOnClickListener(v -> {
                        ThemeHelper.performHaptic(v);
                        selectedCal.setTimeInMillis(cellCal.getTimeInMillis());
                        displayedMonthCal.set(Calendar.YEAR, selectedCal.get(Calendar.YEAR));
                        displayedMonthCal.set(Calendar.MONTH, selectedCal.get(Calendar.MONTH));
                        displayedMonthCal.set(Calendar.DAY_OF_MONTH, 1);
                        renderCalendarHolder[0].run();
                    });

                    cellWrapper.addView(dayView);
                    rowLayout.addView(cellWrapper);
                    gridCal.add(Calendar.DAY_OF_MONTH, 1);
                }
                calendarRowsContainer.addView(rowLayout);
            }
        };

        renderCalendarHolder[0].run();

        btnPrevMonth.setOnClickListener(v -> {
            displayedMonthCal.add(Calendar.MONTH, -1);
            renderCalendarHolder[0].run();
        });

        btnNextMonth.setOnClickListener(v -> {
            displayedMonthCal.add(Calendar.MONTH, 1);
            renderCalendarHolder[0].run();
        });

        for (int i = 0; i < presets.length; i++) {
            final int dayOffset = presetDayOffsets[i];
            presets[i].setOnClickListener(v -> {
                ThemeHelper.performHaptic(v);
                selectedCal.setTimeInMillis(todayCal.getTimeInMillis());
                selectedCal.add(Calendar.DAY_OF_YEAR, dayOffset);
                displayedMonthCal.set(Calendar.YEAR, selectedCal.get(Calendar.YEAR));
                displayedMonthCal.set(Calendar.MONTH, selectedCal.get(Calendar.MONTH));
                displayedMonthCal.set(Calendar.DAY_OF_MONTH, 1);
                renderCalendarHolder[0].run();
            });
        }

        // Action Options
        TextView[] actionViews = {optInsertText, optAttachBadge, optBoth};
        java.util.function.Consumer<Integer> selectAction = (choice) -> {
            actionChoice[0] = choice;
            for (int i = 0; i < actionViews.length; i++) {
                applyPillStyle.accept(actionViews[i], i == choice);
            }
        };
        selectAction.accept(0);

        optInsertText.setOnClickListener(v -> selectAction.accept(0));
        optAttachBadge.setOnClickListener(v -> selectAction.accept(1));
        optBoth.setOnClickListener(v -> selectAction.accept(2));

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnCancel.setOnClickListener(v -> dialog.dismiss());

        btnApply.setOnClickListener(v -> {
            String formattedDate = popupDateFormat.format(selectedCal.getTime());
            String badgeDate = new SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(selectedCal.getTime());

            int choice = actionChoice[0];
            if (choice == 0 || choice == 2) {
                int cursor = Math.max(etBody.getSelectionStart(), 0);
                String insertStr = "\n📅 " + formattedDate + "\n";
                etBody.getText().insert(cursor, insertStr);
            }

            if (choice == 1 || choice == 2) {
                attachedTargetDate = badgeDate;
                updateDateBadgeUI();
            }

            dialog.dismiss();
            Toast.makeText(this, "Date added 📅", Toast.LENGTH_SHORT).show();
        });

        dialog.show();
    }

    private static boolean isSameDay(Calendar c1, Calendar c2) {
        return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR)
                && c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR);
    }

    private void shareCurrentNote() {
        String title = etTitle.getText().toString().trim();
        String bodyHtml = serializeBodyHtml();
        String subject = etSubject != null && etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
        String category = etCategory != null && etCategory.getText() != null ? etCategory.getText().toString().trim() : "";

        if (TextUtils.isEmpty(title) && TextUtils.isEmpty(etBody.getText().toString().trim()) && currentNoteAttachments.isEmpty()) {
            Toast.makeText(this, "Note is empty", Toast.LENGTH_SHORT).show();
            return;
        }

        Note snapshot = new Note(
                Math.max(0, noteId),
                title,
                bodyHtml,
                System.currentTimeMillis(),
                isImportant,
                noteThemeColorHex,
                attachedTargetDate,
                folderId,
                subject,
                category
        );
        List<Note> single = new ArrayList<>();
        single.add(snapshot);

        String bundleTitle = !TextUtils.isEmpty(title) ? title : "ZEN Note";
        NotesSheetHelper.showAiShareBundleSheet(
                this,
                "Share Note & Files",
                bundleTitle,
                null,
                single,
                currentNoteAttachments
        );
    }

    private void handleAttachUriSelected(Uri uri) {
        if (uri == null) return;
        AttachmentHelper.takePersistableReadPermission(this, uri);
        AttachmentHelper.AttachmentMetadata meta = AttachmentHelper.queryMetadata(this, uri);
        String defaultSubject = etSubject != null && etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
        String defaultCategory = etCategory != null && etCategory.getText() != null ? etCategory.getText().toString().trim() : "";

        NotesSheetHelper.showAttachmentMetadataSheet(
                this,
                meta,
                defaultSubject,
                defaultCategory,
                (subject, category, tags) -> ensureNoteSavedThenAttach(uri, meta, subject, category, tags)
        );
    }

    private void ensureNoteSavedThenAttach(
            Uri uri,
            AttachmentHelper.AttachmentMetadata meta,
            String subject,
            String category,
            String tags
    ) {
        String title = etTitle.getText().toString().trim();
        String noteSubject = etSubject != null && etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
        String noteCategory = etCategory != null && etCategory.getText() != null ? etCategory.getText().toString().trim() : "";
        String bodyHtml = serializeBodyHtml();
        long now = System.currentTimeMillis();

        AppDatabase.databaseWriteExecutor.execute(() -> {
            if (existingNote == null || noteId <= 0) {
                Note newNote = new Note(
                        !title.isEmpty() ? title : meta.displayName,
                        bodyHtml,
                        now,
                        isImportant,
                        noteThemeColorHex,
                        attachedTargetDate,
                        folderId,
                        !noteSubject.isEmpty() ? noteSubject : subject,
                        !noteCategory.isEmpty() ? noteCategory : category
                );
                long newId = database.noteDao().insert(newNote);
                newNote.setId((int) newId);
                existingNote = newNote;
                noteId = (int) newId;
                runOnUiThread(() -> {
                    btnDelete.setVisibility(View.VISIBLE);
                    tvEditorTitle.setText("EDIT NOTE");
                    if (TextUtils.isEmpty(etTitle.getText())) {
                        etTitle.setText(newNote.getTitle());
                    }
                    observeNoteAttachments(noteId);
                });
            }

            String uriStr = uri.toString();
            String normalized = FileAttachment.normalizeUriString(uriStr);
            String scopeKey = FileAttachment.buildScopeKey(noteId, folderId);
            int dup = database.fileAttachmentDao().countByScopeAndUri(scopeKey, normalized);
            if (dup > 0) {
                runOnUiThread(() -> Toast.makeText(this, "This file is already linked to this note.", Toast.LENGTH_SHORT).show());
                return;
            }

            FileAttachment att = new FileAttachment(
                    noteId,
                    folderId,
                    uriStr,
                    meta.displayName,
                    meta.mimeType,
                    meta.extension,
                    meta.sizeBytes,
                    subject,
                    category,
                    tags
            );
            try {
                database.fileAttachmentDao().insert(att);
                runOnUiThread(() -> Toast.makeText(this, "File linked (no copy made)", Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Already linked to this note.", Toast.LENGTH_SHORT).show());
            }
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

    private String serializeBodyHtml() {
        Editable bodyEditable = etBody.getText();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return Html.toHtml(bodyEditable, Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE);
        } else {
            return Html.toHtml(bodyEditable);
        }
    }

    private void setupTextWatchers() {
        etTitle.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                updateCounters();
            }
        });

        etBody.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                lastTypedStart = start;
                lastTypedCount = count;
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (isFormattingTextWatcher) return;

                // Real-time styling of newly typed characters based on active Bold / Color states
                if (lastTypedCount > 0) {
                    isFormattingTextWatcher = true;
                    int start = lastTypedStart;
                    int end = Math.min(lastTypedStart + lastTypedCount, s.length());

                    if (start < end) {
                        if (isBoldActive) {
                            s.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_INCLUSIVE);
                        }

                        if (!TextUtils.isEmpty(activeColorHex)) {
                            int color = Color.parseColor(activeColorHex);
                            s.setSpan(new ForegroundColorSpan(color), start, end, Spannable.SPAN_EXCLUSIVE_INCLUSIVE);
                        }
                    }
                    isFormattingTextWatcher = false;
                }

                updateCounters();
            }
        });
    }

    private void updateCounters() {
        String title = etTitle.getText().toString().trim();
        String body = etBody.getText().toString().trim();
        String combined = title + " " + body;

        int charCount = title.length() + body.length();
        int wordCount = 0;

        if (!TextUtils.isEmpty(combined.trim())) {
            String[] words = combined.trim().split("\\s+");
            wordCount = words.length;
        }

        tvWordCount.setText(wordCount + " words • " + charCount + " chars");
    }

    private void saveNoteAndFinish() {
        String title = etTitle.getText().toString().trim();
        Editable bodyEditable = etBody.getText();
        String subject = etSubject != null && etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
        String category = etCategory != null && etCategory.getText() != null ? etCategory.getText().toString().trim() : "";

        if (TextUtils.isEmpty(title) && TextUtils.isEmpty(bodyEditable.toString().trim()) && existingNote == null) {
            finish();
            return;
        }

        String contentToSave = serializeBodyHtml();
        long currentTimestamp = System.currentTimeMillis();

        if (existingNote == null) {
            Note newNote = new Note(title, contentToSave, currentTimestamp, isImportant, noteThemeColorHex,
                    attachedTargetDate, folderId, subject, category);
            AppDatabase.databaseWriteExecutor.execute(() -> database.noteDao().insert(newNote));
        } else {
            existingNote.setTitle(title);
            existingNote.setContent(contentToSave);
            existingNote.setTimestamp(currentTimestamp);
            existingNote.setImportant(isImportant);
            existingNote.setColorHex(noteThemeColorHex);
            existingNote.setTargetDate(attachedTargetDate);
            existingNote.setFolderId(folderId);
            existingNote.setSubject(subject);
            existingNote.setCategory(category);
            AppDatabase.databaseWriteExecutor.execute(() -> database.noteDao().update(existingNote));
        }

        finish();
    }

    private void showDeleteConfirmationDialog() {
        String currentTitle = etTitle != null && etTitle.getText() != null ? etTitle.getText().toString().trim() : "";
        String currentBody = etBody != null && etBody.getText() != null ? etBody.getText().toString() : "";
        long fallbackTs = existingNote != null && existingNote.getTimestamp() > 0
                ? existingNote.getTimestamp()
                : System.currentTimeMillis();

        DeleteConfirmationDialog.showForNote(
                this,
                existingNote,
                currentTitle,
                currentBody,
                isImportant,
                fallbackTs,
                () -> {
                    if (existingNote != null) {
                        AppDatabase.databaseWriteExecutor.execute(() -> {
                            database.fileAttachmentDao().deleteByNoteId(existingNote.getId());
                            database.noteDao().delete(existingNote);
                        });
                        Toast.makeText(NoteEditorActivity.this, "Note deleted (original files untouched)", Toast.LENGTH_SHORT).show();
                        finish();
                    }
                }
        );
    }
}
