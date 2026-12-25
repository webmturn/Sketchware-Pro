package pro.sketchware.activities.settings.fragments.block.selector.details;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.settings.fragments.block.selector.BlockSelectorConsts;
import pro.sketchware.activities.settings.fragments.block.selector.Selector;
import pro.sketchware.databinding.DialogAddCustomActivityBinding;
import pro.sketchware.databinding.DialogSelectorActionsBinding;
import pro.sketchware.databinding.FragmentBlockSelectorManagerBinding;
import pro.sketchware.util.DefinitionFiles;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UI;

public class BlockSelectorDetailsFragment extends BaseFragment {
    private int index;
    private List<Selector> selectors;
    private List<String> items;
    private FragmentBlockSelectorManagerBinding binding;
    private BlockSelectorDetailsAdapter adapter;

    public static BlockSelectorDetailsFragment newInstance(
            int index, ArrayList<Selector> selectors) {
        var fragment = new BlockSelectorDetailsFragment();
        var args = new Bundle();
        args.putInt("index", index);
        args.putParcelableArrayList("selectors", selectors);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentBlockSelectorManagerBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = getArguments();
        index = args == null ? -1 : args.getInt("index", -1);
        selectors = args == null ? null : args.getParcelableArrayList("selectors");
        Selector selector = currentSelector();
        if (selector == null) {
            getParentFragmentManager().popBackStack();
            return;
        }

        configureToolbar(binding.toolbar);
        binding.toolbar.setTitle(selector.getName());
        binding.toolbar.getMenu().clear();

        items = selector.getData();
        adapter = new BlockSelectorDetailsAdapter(items, this::showActionsDialog);
        binding.list.setAdapter(adapter);
        binding.createNew.setOnClickListener(v -> showItemDialog(RecyclerView.NO_POSITION, null));

        UI.addSystemWindowInsetToPadding(binding.appBarLayout, true, true, true, true);
        UI.addSystemWindowInsetToPadding(binding.content, true, false, true, true);
        UI.addSystemWindowInsetToMargin(binding.createNew, false, false, true, true);
    }

    @Nullable
    private Selector currentSelector() {
        if (selectors == null || index < 0 || index >= selectors.size()) return null;
        Selector selector = selectors.get(index);
        return selector != null && selector.isValid() ? selector : null;
    }

    @Nullable
    private String itemAt(int position) {
        return position >= 0 && position < items.size() ? items.get(position) : null;
    }

    private boolean canChangeItem(int position, @Nullable String original) {
        if (binding == null) return false;
        Selector selector = currentSelector();
        if (selector != null
                && selector.getData() == items
                && (original == null || original.equals(itemAt(position)))) {
            return true;
        }
        SketchwareUtil.toastError(getString(R.string.common_error_an_error_occurred));
        return false;
    }

    private void showItemDialog(int position, @Nullable String original) {
        boolean editing = original != null;
        var input = DialogAddCustomActivityBinding.inflate(getLayoutInflater());
        input.activityNameInputLayout.setHint(getString(R.string.selector_hint_item));
        if (editing) input.activityNameInput.setText(original);
        Helper.addClearErrorOnTextChangeTextWatcher(input.activityNameInputLayout);

        AlertDialog dialog =
                new MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(
                                editing
                                        ? R.string.common_word_edit
                                        : R.string.selector_title_new_item)
                        .setPositiveButton(
                                editing ? R.string.common_word_save : R.string.common_word_create,
                                null)
                        .setNegativeButton(R.string.common_word_cancel, null)
                        .setView(input.getRoot())
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            if (!canChangeItem(position, original)) {
                                dialog.dismiss();
                                return;
                            }
                            String value = Helper.getText(input.activityNameInput);
                            if (value.isEmpty()) {
                                input.activityNameInputLayout.setError(
                                        getString(R.string.error_selector_item_required));
                                return;
                            }

                            if (editing) items.set(position, value);
                            else items.add(value);

                            if (saveAll()) dialog.dismiss();
                            else if (editing) items.set(position, original);
                            else items.remove(items.size() - 1);
                        });
    }

    private void showActionsDialog(int position) {
        String original = itemAt(position);
        if (original == null) return;
        var actions = DialogSelectorActionsBinding.inflate(getLayoutInflater());
        AlertDialog dialog =
                new MaterialAlertDialogBuilder(requireActivity())
                        .setTitle(R.string.selector_title_actions)
                        .setView(actions.getRoot())
                        .create();

        actions.export.setVisibility(View.GONE);
        actions.edit.setOnClickListener(
                v -> {
                    dialog.dismiss();
                    if (canChangeItem(position, original)) showItemDialog(position, original);
                });
        actions.delete.setOnClickListener(
                v -> {
                    dialog.dismiss();
                    if (canChangeItem(position, original)) confirmDelete(position, original);
                });
        dialog.show();
    }

    private void confirmDelete(int position, String original) {
        new MaterialAlertDialogBuilder(requireActivity())
                .setTitle(R.string.selector_title_attention)
                .setMessage(R.string.selector_message_delete_item)
                .setPositiveButton(
                        R.string.common_word_yes,
                        (dialog, which) -> {
                            if (!canChangeItem(position, original)) return;
                            items.remove(position);
                            if (!saveAll()) items.add(position, original);
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private boolean saveAll() {
        try {
            for (Selector selector :
                    DefinitionFiles.readList(
                            BlockSelectorConsts.BLOCK_SELECTORS_FILE, Selector.class)) {
                if (!selector.isValid()) throw new IOException("Invalid selector definition");
            }
            DefinitionFiles.write(BlockSelectorConsts.BLOCK_SELECTORS_FILE, selectors);
            adapter.notifyDataSetChanged();
            SketchwareUtil.toast(getString(R.string.common_word_saved));
            return true;
        } catch (IOException e) {
            SketchwareUtil.toastError(getString(R.string.common_error_failed_to_save));
            return false;
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        adapter = null;
    }
}
