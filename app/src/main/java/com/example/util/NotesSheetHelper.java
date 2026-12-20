package com.example.util;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.R;
import com.example.database.AppDatabase;
import com.example.model.FileAttachment;
import com.example.model.Note;
import com.example.model.NoteFolder;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Reusable Material 3 Dark bottom sheets for:
 * 1. Creating or renaming NoteFolders.
 * 2. Editing Attachment metadata (subject, category, topic tags) before linking.
 * 3. AI & Share Bundle sheet (Option A: flat single-folder ZIP for WhatsApp/Files,
 *    Option B: Copy Study Brief + Open AI).
 */
public final class NotesSheetHelper {

    public interface OnFolderSavedListener {
        void onSaved(@NonNull String name, @NonNull String semesterTag);
    }

    public interface OnAttachmentMetaConfirmedListener {
        void onConfirmed(@NonNull String subject, @NonNull String category, @NonNull String topicTags);
    }

    private NotesSheetHelper() {
    }

    public static void showCreateOrRenameFolderSheet(
            @NonNull Activity activity,
            @Nullable NoteFolder existing,
            @Nullable String defaultSemesterTag,
            @NonNull OnFolderSavedListener listener
    ) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_create_folder, null);
        dialog.setContentView(view);
        styleSheetTransparent(dialog);

        TextView tvTitle = view.findViewById(R.id.tv_folder_dialog_title);
        EditText etName = view.findViewById(R.id.et_folder_name);
        EditText etSemester = view.findViewById(R.id.et_folder_semester);
        MaterialButton btnCancel = view.findViewById(R.id.btn_folder_cancel);
        MaterialButton btnSave = view.findViewById(R.id.btn_folder_save);

        if (existing != null) {
            tvTitle.setText("Rename Folder");
            etName.setText(existing.getName());
            etSemester.setText(existing.getSemesterTag());
            btnSave.setText("Save");
        } else {
            tvTitle.setText("New Folder");
            if (!TextUtils.isEmpty(defaultSemesterTag)) {
                etSemester.setText(defaultSemesterTag);
            }
            btnSave.setText("Create");
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnSave.setOnClickListener(v -> {
            String name = etName.getText() != null ? etName.getText().toString().trim() : "";
            String semester = etSemester.getText() != null ? etSemester.getText().toString().trim() : "";
            if (name.isEmpty()) {
                etName.setError("Enter a folder name");
                etName.requestFocus();
                return;
            }
            ThemeHelper.performHaptic(v);
            dialog.dismiss();
            listener.onSaved(name, semester);
        });

        dialog.show();
    }

    public static void showAttachmentMetadataSheet(
            @NonNull Activity activity,
            @NonNull AttachmentHelper.AttachmentMetadata meta,
            @Nullable String defaultSubject,
            @Nullable String defaultCategory,
            @NonNull OnAttachmentMetaConfirmedListener listener
    ) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_attachment_metadata, null);
        dialog.setContentView(view);
        styleSheetTransparent(dialog);

        TextView tvSummary = view.findViewById(R.id.tv_meta_file_summary);
        EditText etSubject = view.findViewById(R.id.et_meta_subject);
        EditText etCategory = view.findViewById(R.id.et_meta_category);
        EditText etTags = view.findViewById(R.id.et_meta_tags);
        MaterialButton btnCancel = view.findViewById(R.id.btn_meta_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.btn_meta_confirm);

        tvSummary.setText(
                meta.displayName
                        + " • " + meta.extension.toUpperCase(Locale.ROOT)
                        + " • " + AttachmentHelper.formatBytes(meta.sizeBytes)
        );

        if (!TextUtils.isEmpty(defaultSubject)) {
            etSubject.setText(defaultSubject);
        }
        if (!TextUtils.isEmpty(defaultCategory)) {
            etCategory.setText(defaultCategory);
        }

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnConfirm.setOnClickListener(v -> {
            String subject = etSubject.getText() != null ? etSubject.getText().toString().trim() : "";
            String category = etCategory.getText() != null ? etCategory.getText().toString().trim() : "";
            String tags = etTags.getText() != null ? etTags.getText().toString().trim() : "";
            ThemeHelper.performHaptic(v);
            dialog.dismiss();
            listener.onConfirmed(subject, category, tags);
        });

        dialog.show();
    }

    public static void showAiShareBundleSheet(
            @NonNull Activity activity,
            @NonNull String sheetTitle,
            @NonNull String bundleTitle,
            @Nullable NoteFolder folder,
            @Nullable List<Note> notes,
            @Nullable List<FileAttachment> attachments
    ) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_ai_share_bundle, null);
        dialog.setContentView(view);
        styleSheetTransparent(dialog);

        TextView tvTitle = view.findViewById(R.id.tv_share_sheet_title);
        TextView tvSummary = view.findViewById(R.id.tv_share_sheet_summary);
        TextView tvSizeWarning = view.findViewById(R.id.tv_bundle_size_warning);
        TextView tvZipDesc = view.findViewById(R.id.tv_zip_action_desc);
        ImageButton btnClose = view.findViewById(R.id.btn_close_share_sheet);
        LinearLayout cardZip = view.findViewById(R.id.card_action_bundle_zip);
        LinearLayout cardAi = view.findViewById(R.id.card_action_ai_brief);
        LinearLayout layoutProgress = view.findViewById(R.id.layout_bundle_progress);
        TextView tvProgressLabel = view.findViewById(R.id.tv_bundle_progress_label);
        ProgressBar pbProgress = view.findViewById(R.id.pb_bundle_progress);
        MaterialButton btnCancelBundle = view.findViewById(R.id.btn_cancel_bundle);

        FolderShareBundler.PreFlightSummary preFlight = FolderShareBundler.preFlightSummary(notes, attachments);

        tvTitle.setText(sheetTitle);
        tvSummary.setText(bundleTitle + " • " + preFlight.toSubtitleString());
        tvZipDesc.setText(
                "Streams " + preFlight.readyFileCount + " healthy "
                        + (preFlight.readyFileCount == 1 ? "file" : "files")
                        + " into one flat ZIP with notes_summary.md & manifest.json at root."
        );

        if (preFlight.isLargeWarning()) {
            tvSizeWarning.setVisibility(View.VISIBLE);
            tvSizeWarning.setText("⚠ Large bundle (" + AttachmentHelper.formatBytes(preFlight.totalEstimatedBytes)
                    + "). WhatsApp may reject oversized ZIPs — consider Google Drive or Files.");
        } else if (preFlight.isMediumWarning()) {
            tvSizeWarning.setVisibility(View.VISIBLE);
            tvSizeWarning.setText("ℹ Bundle is " + AttachmentHelper.formatBytes(preFlight.totalEstimatedBytes)
                    + ". Creation may take a few seconds.");
        } else {
            tvSizeWarning.setVisibility(View.GONE);
        }

        final AtomicBoolean cancelFlag = new AtomicBoolean(false);
        final AtomicBoolean building = new AtomicBoolean(false);

        btnClose.setOnClickListener(v -> {
            if (building.get()) {
                cancelFlag.set(true);
            }
            dialog.dismiss();
        });

        btnCancelBundle.setOnClickListener(v -> {
            cancelFlag.set(true);
            tvProgressLabel.setText("Cancelling...");
        });

        cardZip.setOnClickListener(v -> {
            if (building.get()) return;
            ThemeHelper.performHaptic(v);
            building.set(true);
            cancelFlag.set(false);
            cardZip.setEnabled(false);
            cardZip.setAlpha(0.6f);
            cardAi.setEnabled(false);
            layoutProgress.setVisibility(View.VISIBLE);
            pbProgress.setProgress(0);
            tvProgressLabel.setText("Preparing flat ZIP bundle...");

            String subject = folder != null ? folder.getName() : bundleTitle;

            AppDatabase.databaseWriteExecutor.execute(() -> {
                try {
                    FolderShareBundler.BundleResult result = FolderShareBundler.buildAndroidZipBundle(
                            activity.getApplicationContext(),
                            bundleTitle,
                            subject,
                            notes,
                            attachments,
                            cancelFlag,
                            (done, total, currentName) -> activity.runOnUiThread(() -> {
                                if (!dialog.isShowing()) return;
                                int pct = total > 0 ? (int) ((done * 100L) / total) : 0;
                                pbProgress.setProgress(pct);
                                tvProgressLabel.setText("Bundling " + done + "/" + total + ": " + currentName);
                            })
                    );

                    Uri shareUri = FolderShareBundler.getShareUri(activity, result.zipFile);
                    activity.runOnUiThread(() -> {
                        building.set(false);
                        if (dialog.isShowing()) {
                            dialog.dismiss();
                        }
                        if (activity.isFinishing() || activity.isDestroyed()) return;

                        String msg = "Flat ZIP ready (" + result.bundledFileCount + " files"
                                + (result.skippedFiles.isEmpty() ? "" : ", " + result.skippedFiles.size() + " skipped")
                                + ")";
                        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show();

                        Intent sendIntent = new Intent(Intent.ACTION_SEND);
                        sendIntent.setType("application/zip");
                        sendIntent.putExtra(Intent.EXTRA_STREAM, shareUri);
                        sendIntent.putExtra(Intent.EXTRA_SUBJECT, bundleTitle + " (ZEN Bundle)");
                        sendIntent.putExtra(Intent.EXTRA_TEXT, "ZEN study bundle: " + bundleTitle
                                + " (notes_summary.md + manifest.json + " + result.bundledFileCount + " files in flat root).");
                        sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        try {
                            activity.startActivity(Intent.createChooser(sendIntent, "Share ZIP Bundle via"));
                        } catch (Exception e) {
                            Toast.makeText(activity, "No app available to share ZIP bundle.", Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (Exception e) {
                    activity.runOnUiThread(() -> {
                        building.set(false);
                        cardZip.setEnabled(true);
                        cardZip.setAlpha(1f);
                        cardAi.setEnabled(true);
                        layoutProgress.setVisibility(View.GONE);
                        if (cancelFlag.get()) {
                            Toast.makeText(activity, "ZIP bundle cancelled.", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(activity, "Failed to build ZIP: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            });
        });

        cardAi.setOnClickListener(v -> {
            if (building.get()) return;
            ThemeHelper.performHaptic(v);
            String brief = AttachmentHelper.buildStudyBriefMarkdown(folder, bundleTitle, notes, attachments);
            dialog.dismiss();
            AttachmentHelper.copyStudyBriefAndOpenAi(activity, brief, bundleTitle);
        });

        dialog.setOnDismissListener(d -> {
            if (building.get()) {
                cancelFlag.set(true);
            }
        });

        dialog.show();
    }

    private static void styleSheetTransparent(@NonNull BottomSheetDialog dialog) {
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            }
        });
    }
}
