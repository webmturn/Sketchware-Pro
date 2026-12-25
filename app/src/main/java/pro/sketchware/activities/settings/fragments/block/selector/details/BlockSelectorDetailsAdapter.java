package pro.sketchware.activities.settings.fragments.block.selector.details;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;
import java.util.function.IntConsumer;
import pro.sketchware.databinding.LayoutBlockSelectorBinding;
import pro.sketchware.util.UI;

public class BlockSelectorDetailsAdapter
        extends RecyclerView.Adapter<BlockSelectorDetailsAdapter.ViewHolder> {

    private final List<String> items;
    private final IntConsumer onClick;

    public BlockSelectorDetailsAdapter(List<String> items, IntConsumer onClick) {
        this.items = items;
        this.onClick = onClick;
    }

    @Override
    public int getItemCount() {
        return items.size();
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
        holder.binding.name.setText(items.get(position));
        holder.itemView.setBackgroundResource(UI.getShapedBackgroundForList(items, position));
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        private final LayoutBlockSelectorBinding binding;

        ViewHolder(LayoutBlockSelectorBinding binding, IntConsumer onClick) {
            super(binding.getRoot());
            this.binding = binding;

            itemView.setOnClickListener(
                    v -> {
                        int position = getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION) {
                            onClick.accept(position);
                        }
                    });
        }
    }
}
