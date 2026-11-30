package org.schabi.newpipe.info_list.holder;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.image.CoilHelper;
import org.schabi.newpipe.util.image.ImageStrategy;

/**
 * Card layout for stream. Mushahad: YouTube-style, with the channel avatar next to the
 * title and a ⋮ button that opens the same menu as a long press.
 */
public class StreamCardInfoItemHolder extends StreamInfoItemHolder {
    private final ImageView uploaderAvatarView;
    private final View moreButton;

    public StreamCardInfoItemHolder(final InfoItemBuilder infoItemBuilder, final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_stream_card_item, parent);
        uploaderAvatarView = itemView.findViewById(R.id.itemUploaderAvatarView);
        moreButton = itemView.findViewById(R.id.itemMoreButton);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);
        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;

        if (uploaderAvatarView != null) {
            if (ImageStrategy.shouldLoadImages() && !item.getUploaderAvatars().isEmpty()) {
                uploaderAvatarView.setVisibility(View.VISIBLE);
                CoilHelper.INSTANCE.loadAvatar(uploaderAvatarView, item.getUploaderAvatars());
            } else {
                uploaderAvatarView.setVisibility(View.GONE);
            }
        }

        if (moreButton != null) {
            moreButton.setOnClickListener(v -> {
                if (itemBuilder.getOnStreamSelectedListener() != null) {
                    itemBuilder.getOnStreamSelectedListener().held(item);
                }
            });
        }
    }
}
