package com.example.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.R;
import com.example.model.NoteFolder;
import com.example.util.AttachmentHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RecyclerView adapter displaying hierarchical NoteFolder cards with note counts,
 * attachment counts, total estimated size, unlinked warning badge, AI/Share action, and overflow.
 */
public class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.FolderViewHolder> {

    public static class FolderStats {
        public final int noteCount;
        public final int attachmentCount;
        public final long totalBytes;
        public final int unlinkedCount;

        public FolderStats(int noteCount, int attachmentCount, long totalBytes, int unlinkedCount) {
            this.noteCount = noteCount;
            this.attachmentCount = attachmentCount;
            this.totalBytes = totalBytes;
            this.unlinkedCount = unlinkedCount;
        }
    }

    public interface OnFolderActionListener {
        void onFolderClick(NoteFolder folder);
        void onFolderAiShare(NoteFolder folder);
        void onFolderMoreClick(NoteFolder folder, View anchor);
    }

    private List<NoteFolder> folders = new ArrayList<>();
    private Map<Integer, FolderStats> statsMap = new HashMap<>();
    private final OnFolderActionListener listener;

    public FolderAdapter(OnFolderActionListener listener) {
        this.listener = listener;
    }

    public void setData(List<NoteFolder> newFolders, Map<Integer, FolderStats> newStats) {
        this.folders = newFolders != null ? new ArrayList<>(newFolders) : new ArrayList<>();
        this.statsMap = newStats != null ? new HashMap<>(newStats) : new HashMap<>();
        notifyDataSetChanged();
    }

    public void setFolders(List<NoteFolder> newFolders) {
        this.folders = newFolders != null ? new ArrayList<>(newFolders) : new ArrayList<>();
        notifyDataSetChanged();
    }

    public void setStats(Map<Integer, FolderStats> newStats) {
        this.statsMap = newStats != null ? new HashMap<>(newStats) : new HashMap<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public FolderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_folder_card, parent, false);
        return new FolderViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FolderViewHolder holder, int position) {
        NoteFolder folder = folders.get(position);
        FolderStats stats = statsMap.get(folder.getId());
        holder.bind(folder, stats, listener);
    }

    @Override
    public int getItemCount() {
        return folders.size();
    }

    static class FolderViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvName;
        private final TextView tvMeta;
        private final TextView tvRelinkBadge;
        private final ImageButton btnAiShare;
        private final ImageButton btnMore;

        FolderViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_folder_name);
            tvMeta = itemView.findViewById(R.id.tv_folder_meta);
            tvRelinkBadge = itemView.findViewById(R.id.tv_folder_relink_badge);
            btnAiShare = itemView.findViewById(R.id.btn_folder_ai_share);
            btnMore = itemView.findViewById(R.id.btn_folder_more);
        }

        void bind(NoteFolder folder, FolderStats stats, OnFolderActionListener listener) {
            tvName.setText(folder.getDisplayLabel());

            if (stats != null) {
                String notesPart = stats.noteCount + (stats.noteCount == 1 ? " Note" : " Notes");
                String filesPart = stats.attachmentCount + (stats.attachmentCount == 1 ? " File" : " Files");
                String meta = notesPart + " • " + filesPart;
                if (stats.totalBytes > 0) {
                    meta += " • " + AttachmentHelper.formatBytes(stats.totalBytes);
                }
                tvMeta.setText(meta);

                if (stats.unlinkedCount > 0) {
                    tvRelinkBadge.setVisibility(View.VISIBLE);
                    tvRelinkBadge.setText("⚠ " + stats.unlinkedCount
                            + (stats.unlinkedCount == 1 ? " file needs relinking" : " files need relinking"));
                } else {
                    tvRelinkBadge.setVisibility(View.GONE);
                }
            } else {
                tvMeta.setText("0 Notes • 0 Files");
                tvRelinkBadge.setVisibility(View.GONE);
            }

            itemView.setOnClickListener(v -> {
                if (listener != null) listener.onFolderClick(folder);
            });
            btnAiShare.setOnClickListener(v -> {
                if (listener != null) listener.onFolderAiShare(folder);
            });
            btnMore.setOnClickListener(v -> {
                if (listener != null) listener.onFolderMoreClick(folder, v);
            });
        }
    }
}
