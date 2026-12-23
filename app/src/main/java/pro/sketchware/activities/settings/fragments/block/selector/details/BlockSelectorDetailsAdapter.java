package pro.sketchware.activities.settings.fragments.block.selector.details;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import pro.sketchware.activities.settings.fragments.block.selector.BlockSelectorAdapter.OnClickListener;
import pro.sketchware.databinding.LayoutBlockSelectorBinding;
import pro.sketchware.util.UI;

public class BlockSelectorDetailsAdapter
        extends ListAdapter<String, BlockSelectorDetailsAdapter.ViewHolder> {

    private final OnClickListener onClick;

    public BlockSelectorDetailsAdapter(OnClickListener onClick) {
        super(new ItemDiff());
        this.onClick = onClick;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutBlockSelectorBinding binding =
                LayoutBlockSelectorBinding.inflate(
                        LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding, onClick);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.binding.name.setText(getItem(position));
        holder.itemView.setBackgroundResource(
                UI.getShapedBackgroundForList(getCurrentList(), position));
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        private final LayoutBlockSelectorBinding binding;

        ViewHolder(LayoutBlockSelectorBinding binding, OnClickListener onClick) {
            super(binding.getRoot());
            this.binding = binding;

            itemView.setOnClickListener(
                    v -> {
                        int position = getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION) {
                            onClick.onClick(null, position);
                        }
                    });
        }
    }

    private static final class ItemDiff extends DiffUtil.ItemCallback<String> {
        @Override
        public boolean areItemsTheSame(@NonNull String oldItem, @NonNull String newItem) {
            return oldItem.equals(newItem);
        }

        @Override
        public boolean areContentsTheSame(@NonNull String oldItem, @NonNull String newItem) {
            return oldItem.equals(newItem);
        }
    }
}
