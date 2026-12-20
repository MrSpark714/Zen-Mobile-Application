package com.example.adapter;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.R;
import com.example.database.AppDatabase;
import com.example.model.FileAttachment;
import com.example.util.AttachmentHelper;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * RecyclerView adapter for linked SAF FileAttachment items.
 * - Healthy PDF / DOC(X) / TXT / IMG cards with Open & Unlink controls.
 * - Async downsampled thumbnail preview directly from ContentResolver (zero permanent disk copies).
 * - Dashed Ghost card for NEEDS_RELINK items with Relink & Unlink controls.
 */
public class FileAttachmentAdapter extends RecyclerView.Adapter<FileAttachmentAdapter.AttachmentViewHolder> {

    public interface OnAttachmentActionListener {
        void onOpenAttachment(FileAttachment attachment);
        void onUnlinkAttachment(FileAttachment attachment);
        void onRelinkAttachment(FileAttachment attachment);
    }

    private List<FileAttachment> items = new ArrayList<>();
    private final OnAttachmentActionListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public FileAttachmentAdapter(OnAttachmentActionListener listener) {
        this.listener = listener;
    }

    public void setAttachments(List<FileAttachment> newItems) {
        this.items = newItems != null ? new ArrayList<>(newItems) : new ArrayList<>();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public AttachmentViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_file_attachment, parent, false);
        return new AttachmentViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull AttachmentViewHolder holder, int position) {
        FileAttachment att = items.get(position);
        holder.bind(att, listener, mainHandler);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class AttachmentViewHolder extends RecyclerView.ViewHolder {
        private final MaterialCardView cardHealthy;
        private final FrameLayout layoutFileBadge;
        private final ImageView ivFileIcon;
        private final ImageView ivThumbnail;
        private final FrameLayout badgeThumbClip;
        private final TextView tvName;
        private final TextView tvMeta;
        private final MaterialButton btnOpen;
        private final ImageButton btnUnlink;

        private final LinearLayout cardGhost;
        private final TextView tvGhostName;
        private final TextView tvGhostStatus;
        private final MaterialButton btnRelink;
        private final ImageButton btnGhostUnlink;

        private String boundUriTag = "";

        AttachmentViewHolder(@NonNull View itemView) {
            super(itemView);
            cardHealthy = itemView.findViewById(R.id.card_attachment_healthy);
            layoutFileBadge = itemView.findViewById(R.id.layout_file_badge);
            ivFileIcon = itemView.findViewById(R.id.iv_file_icon);
            ivThumbnail = itemView.findViewById(R.id.iv_file_thumbnail);
            badgeThumbClip = itemView.findViewById(R.id.badge_thumb_clip);
            tvName = itemView.findViewById(R.id.tv_attachment_name);
            tvMeta = itemView.findViewById(R.id.tv_attachment_meta);
            btnOpen = itemView.findViewById(R.id.btn_open_attachment);
            btnUnlink = itemView.findViewById(R.id.btn_unlink_attachment);

            cardGhost = itemView.findViewById(R.id.card_attachment_ghost);
            tvGhostName = itemView.findViewById(R.id.tv_ghost_name);
            tvGhostStatus = itemView.findViewById(R.id.tv_ghost_status);
            btnRelink = itemView.findViewById(R.id.btn_relink_file);
            btnGhostUnlink = itemView.findViewById(R.id.btn_ghost_unlink);
        }

        void bind(FileAttachment att, OnAttachmentActionListener listener, Handler mainHandler) {
            Context ctx = itemView.getContext();
            boundUriTag = att.getUriString();

            if (att.isNeedsRelink()) {
                cardHealthy.setVisibility(View.GONE);
                cardGhost.setVisibility(View.VISIBLE);
                tvGhostName.setText(att.getDisplayName());
                String statusText = "⚠ File unlinked (Path broken)";
                if (!att.getCategory().isEmpty()) {
                    statusText += " • " + att.getCategory();
                }
                tvGhostStatus.setText(statusText);

                cardGhost.setOnClickListener(v -> {
                    if (listener != null) listener.onRelinkAttachment(att);
                });
                btnRelink.setOnClickListener(v -> {
                    if (listener != null) listener.onRelinkAttachment(att);
                });
                btnGhostUnlink.setOnClickListener(v -> {
                    if (listener != null) listener.onUnlinkAttachment(att);
                });
                return;
            }

            cardGhost.setVisibility(View.GONE);
            cardHealthy.setVisibility(View.VISIBLE);

            tvName.setText(att.getDisplayName());

            List<String> metaParts = new ArrayList<>();
            metaParts.add(AttachmentHelper.formatBytes(att.getSizeBytes()));
            metaParts.add(att.getExtension().toUpperCase(Locale.ROOT));
            if (!att.getCategory().isEmpty()) {
                metaParts.add(att.getCategory());
            }
            if (!att.getTopicTags().isEmpty()) {
                metaParts.add(att.getTopicTags());
            }
            tvMeta.setText(TextUtils.join(" • ", metaParts));

            // Configure badge icon & colors
            ivThumbnail.setVisibility(View.GONE);
            ivThumbnail.setImageDrawable(null);
            badgeThumbClip.setVisibility(View.GONE);
            ivFileIcon.setVisibility(View.VISIBLE);

            String ext = att.getExtension();
            if (FileAttachment.EXT_PDF.equals(ext)) {
                layoutFileBadge.setBackgroundResource(R.drawable.bg_icon_badge_pdf);
                ivFileIcon.setImageResource(R.drawable.ic_pdf);
                ivFileIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.zen_danger));
            } else if (FileAttachment.EXT_DOC.equals(ext) || FileAttachment.EXT_DOCX.equals(ext)) {
                layoutFileBadge.setBackgroundResource(R.drawable.bg_icon_badge_doc);
                ivFileIcon.setImageResource(R.drawable.ic_doc);
                ivFileIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.zen_secondary));
            } else if (FileAttachment.EXT_TXT.equals(ext)) {
                layoutFileBadge.setBackgroundResource(R.drawable.bg_icon_badge_txt);
                ivFileIcon.setImageResource(R.drawable.ic_txt);
                ivFileIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.zen_accent));
            } else if (FileAttachment.EXT_IMG.equals(ext)) {
                layoutFileBadge.setBackgroundResource(R.drawable.bg_icon_badge_img);
                ivFileIcon.setImageResource(R.drawable.ic_broken_image);
                ivFileIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.zen_tertiary_light));
                loadDownsampledThumbnail(ctx, att.getUriString(), mainHandler);
            } else {
                layoutFileBadge.setBackgroundResource(R.drawable.bg_icon_badge_broken);
                ivFileIcon.setImageResource(R.drawable.ic_attach_file);
                ivFileIcon.setColorFilter(ContextCompat.getColor(ctx, R.color.zen_text_secondary));
            }

            cardHealthy.setOnClickListener(v -> {
                if (listener != null) listener.onOpenAttachment(att);
            });
            btnOpen.setOnClickListener(v -> {
                if (listener != null) listener.onOpenAttachment(att);
            });
            btnUnlink.setOnClickListener(v -> {
                if (listener != null) listener.onUnlinkAttachment(att);
            });
        }

        private void loadDownsampledThumbnail(Context context, String uriString, Handler mainHandler) {
            if (TextUtils.isEmpty(uriString)) return;
            final String expectedTag = uriString;
            final Context appCtx = context.getApplicationContext();

            AppDatabase.databaseWriteExecutor.execute(() -> {
                Bitmap bitmap = decodeSampledThumbnail(appCtx, expectedTag, 112, 112);
                if (bitmap != null) {
                    mainHandler.post(() -> {
                        if (expectedTag.equals(boundUriTag)) {
                            ivThumbnail.setImageBitmap(bitmap);
                            ivThumbnail.setVisibility(View.VISIBLE);
                            badgeThumbClip.setVisibility(View.VISIBLE);
                            ivFileIcon.setVisibility(View.GONE);
                        } else {
                            bitmap.recycle();
                        }
                    });
                }
            });
        }

        private static Bitmap decodeSampledThumbnail(Context context, String uriString, int reqW, int reqH) {
            try {
                Uri uri = Uri.parse(uriString);
                BitmapFactory.Options boundsOpts = new BitmapFactory.Options();
                boundsOpts.inJustDecodeBounds = true;
                try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                    if (is == null) return null;
                    BitmapFactory.decodeStream(is, null, boundsOpts);
                }
                int sampleSize = 1;
                int halfH = boundsOpts.outHeight / 2;
                int halfW = boundsOpts.outWidth / 2;
                while (halfH / sampleSize >= reqH && halfW / sampleSize >= reqW) {
                    sampleSize *= 2;
                }
                BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
                decodeOpts.inSampleSize = Math.max(1, sampleSize);
                try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                    if (is == null) return null;
                    return BitmapFactory.decodeStream(is, null, decodeOpts);
                }
            } catch (Exception ignored) {
                return null;
            }
        }
    }
}
