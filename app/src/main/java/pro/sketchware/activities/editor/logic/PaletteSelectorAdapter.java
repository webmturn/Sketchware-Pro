package pro.sketchware.activities.editor.logic;

import static com.google.android.material.color.MaterialColors.harmonizeWithPrimary;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;
import java.util.List;
import java.util.function.IntConsumer;
import pro.sketchware.activities.editor.logic.PaletteSelector.Category;
import pro.sketchware.databinding.PaletteSelectorItemBinding;

public class PaletteSelectorAdapter
        extends RecyclerView.Adapter<PaletteSelectorAdapter.PaletteSelectorViewHolder> {

    private final List<Category> paletteList;
    private final IntConsumer onCategorySelected;
    private int selectedPosition = -1;

    public PaletteSelectorAdapter(List<Category> paletteList, IntConsumer onCategorySelected) {
        this.paletteList = paletteList;
        this.onCategorySelected = onCategorySelected;
    }

    @NonNull
    @Override
    public PaletteSelectorViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        PaletteSelectorItemBinding binding =
                PaletteSelectorItemBinding.inflate(
                        LayoutInflater.from(parent.getContext()), parent, false);
        return new PaletteSelectorViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull PaletteSelectorViewHolder holder, int position) {
        Category item = paletteList.get(position);
        int color = harmonizeWithPrimary(holder.itemView.getContext(), item.color());
        boolean selected = position == selectedPosition;

        holder.binding.tvCategory.setText(item.text());
        holder.binding.bg.setBackgroundTintList(ColorStateList.valueOf(color));
        holder.itemView.setSelected(selected);
        holder.itemView.setBackgroundTintList(
                ColorStateList.valueOf(
                        selected ? ColorUtils.setAlphaComponent(color, 42) : Color.TRANSPARENT));
        holder.itemView.setOnClickListener(v -> selectPosition(holder.getBindingAdapterPosition()));
    }

    @Override
    public int getItemCount() {
        return paletteList.size();
    }

    public boolean selectPaletteById(int tag) {
        for (int i = 0; i < paletteList.size(); i++) {
            if (paletteList.get(i).index() == tag) {
                selectPosition(i);
                return true;
            }
        }
        return false;
    }

    public void selectPosition(int position) {
        if (position < 0 || position >= paletteList.size()) return;
        int previous = selectedPosition;
        selectedPosition = position;
        if (previous != position) {
            if (previous >= 0 && previous < paletteList.size()) notifyItemChanged(previous);
            notifyItemChanged(position);
        }
        onCategorySelected.accept(paletteList.get(position).index());
    }

    public static class PaletteSelectorViewHolder extends RecyclerView.ViewHolder {
        final PaletteSelectorItemBinding binding;

        public PaletteSelectorViewHolder(PaletteSelectorItemBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
