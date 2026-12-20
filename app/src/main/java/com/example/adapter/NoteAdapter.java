package com.example.adapter;

import android.graphics.Color;
import android.os.Build;
import android.text.Html;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.example.R;
import com.example.model.Note;
import com.example.util.ThemeHelper;
import com.google.android.material.card.MaterialCardView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * NoteAdapter renders Note cards with:
 * - Pinned / Important badge + Target date pill
 * - Rich text content preview stripping
 * - Subject / Category footer metadata
 * - Attachment count pill (e.g. "2 files")
 * - AI / Share sparkle icon button
 * - Optional multi-select mode (long-press to select notes for AI brief / ZIP bundling)
 */
public class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.NoteViewHolder> {

    private List<Note> notes = new ArrayList<>();
    private Map<Integer, Integer> attachmentCounts = new HashMap<>();
    private final Set<Integer> selectedNoteIds = new HashSet<>();
    private boolean multiSelectMode = false;

    private final OnNoteClickListener listener;
    private OnNoteAiShareListener aiShareListener;
    private OnSelectionChangedListener selectionChangedListener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("MMM d • h:mm a", Locale.getDefault());

    public interface OnNoteClickListener {
        void onNoteClick(Note note);
        void onNoteDelete(Note note);
    }

    public interface OnNoteAiShareListener {
        void onNoteAiShare(Note note);
    }

    public interface OnSelectionChangedListener {
        void onSelectionChanged(int selectedCount);
    }

    public NoteAdapter(OnNoteClickListener listener) {
        this.listener = listener;
    }

    public void setAiShareListener(OnNoteAiShareListener aiShareListener) {
        this.aiShareListener = aiShareListener;
    }

    public void setSelectionChangedListener(OnSelectionChangedListener selectionChangedListener) {
        this.selectionChangedListener = selectionChangedListener;
    }

    public void setAttachmentCounts(Map<Integer, Integer> counts) {
        this.attachmentCounts = counts != null ? new HashMap<>(counts) : new HashMap<>();
        notifyDataSetChanged();
    }

    public boolean isMultiSelectMode() {
        return multiSelectMode;
    }

    public List<Note> getSelectedNotes() {
        List<Note> result = new ArrayList<>();
        for (Note n : notes) {
            if (selectedNoteIds.contains(n.getId())) {
                result.add(n);
            }
        }
        return result;
    }

    public void clearSelection() {
        selectedNoteIds.clear();
        multiSelectMode = false;
        notifyDataSetChanged();
        if (selectionChangedListener != null) {
            selectionChangedListener.onSelectionChanged(0);
        }
    }

    private void toggleSelection(Note note) {
        if (selectedNoteIds.contains(note.getId())) {
            selectedNoteIds.remove(note.getId());
            if (selectedNoteIds.isEmpty()) {
                multiSelectMode = false;
            }
        } else {
            selectedNoteIds.add(note.getId());
            multiSelectMode = true;
        }
        notifyDataSetChanged();
        if (selectionChangedListener != null) {
            selectionChangedListener.onSelectionChanged(selectedNoteIds.size());
        }
    }

    public void setNotes(final List<Note> newNotes) {
        if (newNotes == null) {
            this.notes.clear();
            notifyDataSetChanged();
            return;
        }

        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return notes.size();
            }

            @Override
            public int getNewListSize() {
                return newNotes.size();
            }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return notes.get(oldItemPosition).getId() == newNotes.get(newItemPosition).getId();
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                Note oldItem = notes.get(oldItemPosition);
                Note newItem = newNotes.get(newItemPosition);
                return TextUtils.equals(oldItem.getTitle(), newItem.getTitle()) &&
                        TextUtils.equals(oldItem.getContent(), newItem.getContent()) &&
                        oldItem.getTimestamp() == newItem.getTimestamp() &&
                        oldItem.isImportant() == newItem.isImportant() &&
                        TextUtils.equals(oldItem.getColorHex(), newItem.getColorHex()) &&
                        TextUtils.equals(oldItem.getTargetDate(), newItem.getTargetDate()) &&
                        TextUtils.equals(oldItem.getSubject(), newItem.getSubject()) &&
                        TextUtils.equals(oldItem.getCategory(), newItem.getCategory());
            }
        });

        this.notes = new ArrayList<>(newNotes);
        diffResult.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public NoteViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_note, parent, false);
        return new NoteViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull NoteViewHolder holder, int position) {
        Note currentNote = notes.get(position);
        int attCount = attachmentCounts.containsKey(currentNote.getId())
                ? attachmentCounts.get(currentNote.getId())
                : 0;
        boolean selected = selectedNoteIds.contains(currentNote.getId());
        holder.bind(currentNote, attCount, selected, multiSelectMode, dateFormat,
                listener, aiShareListener, this::toggleSelection);
    }

    @Override
    public int getItemCount() {
        return notes.size();
    }

    public static class NoteViewHolder extends RecyclerView.ViewHolder {

        private final MaterialCardView cardNote;
        private final TextView tvTitle;
        private final TextView tvPreview;
        private final TextView tvDate;
        private final ImageButton btnAiShare;
        private final ImageButton btnDelete;
        private final LinearLayout pillAttachments;
        private final TextView tvAttachmentCount;

        private final LinearLayout layoutBadgesRow;
        private final LinearLayout badgeImportant;
        private final LinearLayout badgeDate;
        private final TextView tvBadgeDateText;

        public NoteViewHolder(@NonNull View itemView) {
            super(itemView);
            cardNote = itemView.findViewById(R.id.card_note);
            tvTitle = itemView.findViewById(R.id.tv_note_title);
            tvPreview = itemView.findViewById(R.id.tv_note_preview);
            tvDate = itemView.findViewById(R.id.tv_note_date);
            btnAiShare = itemView.findViewById(R.id.btn_note_ai_share);
            btnDelete = itemView.findViewById(R.id.btn_delete_note);
            pillAttachments = itemView.findViewById(R.id.pill_note_attachments);
            tvAttachmentCount = itemView.findViewById(R.id.tv_note_attachment_count);

            layoutBadgesRow = itemView.findViewById(R.id.layout_badges_row);
            badgeImportant = itemView.findViewById(R.id.badge_important);
            badgeDate = itemView.findViewById(R.id.badge_date);
            tvBadgeDateText = itemView.findViewById(R.id.tv_badge_date_text);
        }

        public void bind(
                final Note note,
                final int attachmentCount,
                final boolean selected,
                final boolean multiSelectMode,
                SimpleDateFormat dateFormat,
                final OnNoteClickListener listener,
                final OnNoteAiShareListener aiShareListener,
                final java.util.function.Consumer<Note> toggleSelection
        ) {
            boolean showBadges = false;
            int accentColor = ThemeHelper.getAccentColor(itemView.getContext());

            if (note.isImportant()) {
                badgeImportant.setVisibility(View.VISIBLE);
                ImageView ivStar = badgeImportant.findViewById(R.id.iv_badge_important_star);
                TextView tvLabel = badgeImportant.findViewById(R.id.tv_badge_important_label);
                if (ivStar != null) ivStar.setColorFilter(accentColor);
                if (tvLabel != null) tvLabel.setTextColor(accentColor);
                showBadges = true;
            } else {
                badgeImportant.setVisibility(View.GONE);
            }

            if (!TextUtils.isEmpty(note.getTargetDate())) {
                badgeDate.setVisibility(View.VISIBLE);
                tvBadgeDateText.setText(note.getTargetDate());
                showBadges = true;
            } else {
                badgeDate.setVisibility(View.GONE);
            }

            layoutBadgesRow.setVisibility(showBadges ? View.VISIBLE : View.GONE);

            // Stroke highlights selection first, else note color, else default border
            if (selected) {
                cardNote.setStrokeColor(accentColor);
                cardNote.setStrokeWidth((int) (2 * itemView.getResources().getDisplayMetrics().density));
                cardNote.setCardBackgroundColor(Color.parseColor("#232A19"));
            } else {
                cardNote.setStrokeWidth((int) (1 * itemView.getResources().getDisplayMetrics().density));
                cardNote.setCardBackgroundColor(ContextCompat.getColor(itemView.getContext(), R.color.zen_surface));
                if (!TextUtils.isEmpty(note.getColorHex())) {
                    try {
                        cardNote.setStrokeColor(Color.parseColor(note.getColorHex()));
                    } catch (Exception e) {
                        cardNote.setStrokeColor(ContextCompat.getColor(itemView.getContext(), R.color.zen_border));
                    }
                } else {
                    cardNote.setStrokeColor(ContextCompat.getColor(itemView.getContext(), R.color.zen_border));
                }
            }

            // Title
            tvTitle.setText(!TextUtils.isEmpty(note.getTitle()) ? note.getTitle() : "Untitled");

            // Content preview
            if (!TextUtils.isEmpty(note.getContent())) {
                String content = note.getContent();
                CharSequence cleanText;
                if (content.contains("<") && content.contains(">")) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        cleanText = Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT);
                    } else {
                        cleanText = Html.fromHtml(content);
                    }
                } else {
                    cleanText = content;
                }
                tvPreview.setText(cleanText.toString().trim());
                tvPreview.setVisibility(View.VISIBLE);
            } else {
                tvPreview.setVisibility(View.GONE);
            }

            // Footer: Timestamp • Subject • Category
            List<String> footerParts = new ArrayList<>();
            if (note.getTimestamp() > 0) {
                footerParts.add(dateFormat.format(new Date(note.getTimestamp())));
            }
            if (!note.getSubject().isEmpty()) {
                footerParts.add(note.getSubject());
            }
            if (!note.getCategory().isEmpty()) {
                footerParts.add("#" + note.getCategory().toLowerCase(Locale.ROOT).replace(" ", "-"));
            }
            if (!footerParts.isEmpty()) {
                tvDate.setText(TextUtils.join(" • ", footerParts));
                tvDate.setVisibility(View.VISIBLE);
            } else {
                tvDate.setVisibility(View.GONE);
            }

            // Attachment count pill
            if (attachmentCount > 0) {
                pillAttachments.setVisibility(View.VISIBLE);
                tvAttachmentCount.setText(attachmentCount + (attachmentCount == 1 ? " file" : " files"));
            } else {
                pillAttachments.setVisibility(View.GONE);
            }

            // AI/Share button
            if (btnAiShare != null) {
                btnAiShare.setVisibility(aiShareListener != null && !multiSelectMode ? View.VISIBLE : View.GONE);
                btnAiShare.setOnClickListener(v -> {
                    if (aiShareListener != null) {
                        aiShareListener.onNoteAiShare(note);
                    }
                });
            }

            btnDelete.setVisibility(multiSelectMode ? View.GONE : View.VISIBLE);

            itemView.setOnClickListener(v -> {
                if (multiSelectMode) {
                    toggleSelection.accept(note);
                } else if (listener != null) {
                    listener.onNoteClick(note);
                }
            });

            itemView.setOnLongClickListener(v -> {
                ThemeHelper.performHaptic(v);
                toggleSelection.accept(note);
                return true;
            });

            btnDelete.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onNoteDelete(note);
                }
            });
        }
    }
}
