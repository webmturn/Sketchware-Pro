package pro.sketchware.activities.settings.fragments.block.selector;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import pro.sketchware.databinding.LayoutBlockSelectorBinding;
import pro.sketchware.util.UI;

public class BlockSelectorAdapter
        extends ListAdapter<
                BlockSelectorAdapter.Row, BlockSelectorAdapter.BlockSelectorAdapterViewHolder> {

    record Row(Selector selector, int background) {}

    private final OnClickListener onClick;
    private final OnLongClickListener onLongClick;

    public BlockSelectorAdapter(OnClickListener onClick, OnLongClickListener onLongClick) {
        super(new BlockSelectorAdapterDiffCallback());
        this.onClick = onClick;
        this.onLongClick = onLongClick;
    }

    void submitSelectors(List<Selector> selectors) {
        // The old last row loses its rounded bottom when another selector is added.
        var rows = new ArrayList<Row>(selectors.size());
        for (int i = 0; i < selectors.size(); i++) {
            rows.add(new Row(selectors.get(i), UI.getShapedBackgroundForList(selectors, i)));
        }
        submitList(rows);
    }

    @NonNull
    @Override
    public BlockSelectorAdapterViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent, int viewType) {
        LayoutBlockSelectorBinding binding =
                LayoutBlockSelectorBinding.inflate(
                        LayoutInflater.from(parent.getContext()), parent, false);
        return new BlockSelectorAdapterViewHolder(binding, onClick, onLongClick);
    }

    @Override
    public void onBindViewHolder(@NonNull BlockSelectorAdapterViewHolder holder, int position) {
        holder.bind(getItem(position));
    }

    public interface OnClickListener {
        void onClick(Selector selector, int position);
    }

    public interface OnLongClickListener {
        void onLongClick(Selector selector, int position);
    }

    public static class BlockSelectorAdapterViewHolder extends RecyclerView.ViewHolder {
        private final LayoutBlockSelectorBinding binding;
        private Selector currentSelector;

        public BlockSelectorAdapterViewHolder(
                LayoutBlockSelectorBinding binding,
                OnClickListener onClick,
                OnLongClickListener onLongClick) {
            super(binding.getRoot());
            this.binding = binding;
            itemView.setOnClickListener(
                    v -> {
                        int position = getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION) {
                            onClick.onClick(currentSelector, position);
                        }
                    });

            itemView.setOnLongClickListener(
                    v -> {
                        int position = getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION) {
                            onLongClick.onLongClick(currentSelector, position);
                        }
                        return true;
                    });
        }

        void bind(Row row) {
            currentSelector = row.selector();
            binding.name.setText(currentSelector.getName());
            itemView.setBackgroundResource(row.background());
        }
    }

    private static class BlockSelectorAdapterDiffCallback extends DiffUtil.ItemCallback<Row> {
        @Override
        public boolean areItemsTheSame(@NonNull Row oldItem, @NonNull Row newItem) {
            return oldItem.selector().getName().equals(newItem.selector().getName());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row oldItem, @NonNull Row newItem) {
            return oldItem.equals(newItem);
        }
    }
}
