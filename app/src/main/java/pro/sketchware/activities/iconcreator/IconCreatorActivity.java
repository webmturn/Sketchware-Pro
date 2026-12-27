package pro.sketchware.activities.iconcreator;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.GradientDrawable.Orientation;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.projects.MyProjectSettingActivity;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.ActivityIconCreatorBinding;
import pro.sketchware.graphics.BitmapUtil;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UI;
import pro.sketchware.util.io.UriPathResolver;
import pro.sketchware.widgets.ColorPickerDialog;

public class IconCreatorActivity extends BaseAppCompatActivity {
    private static final int PREVIEW_SIZE_PX = 96;
    private static final Map<Integer, Orientation> GRADIENT_DIRECTIONS =
            Map.of(
                    R.id.chip_trbl, Orientation.TR_BL,
                    R.id.chip_lt, Orientation.LEFT_RIGHT,
                    R.id.chip_top, Orientation.BOTTOM_TOP,
                    R.id.chip_bltr, Orientation.BL_TR,
                    R.id.chip_rt, Orientation.RIGHT_LEFT,
                    R.id.chip_tlrb, Orientation.TL_BR,
                    R.id.chip_bt, Orientation.TOP_BOTTOM);

    private enum Texture {
        TECH(0, R.id.texture1, R.drawable.pattern_tech),
        SEQUENCE(1, R.id.texture2, R.drawable.pattern_seq),
        WAVES(2, R.id.texture3, R.drawable.pattern_waves),
        CUSTOM(3, R.id.texture4, 0);

        final int savedId;
        final int buttonId;
        final int pattern;

        Texture(int savedId, int buttonId, int pattern) {
            this.savedId = savedId;
            this.buttonId = buttonId;
            this.pattern = pattern;
        }
    }

    private ActivityResultLauncher<Intent> iconPickerLauncher;
    private ActivityResultLauncher<Intent> croppedIconPickerLauncher;
    private ActivityResultLauncher<Intent> texturePickerLauncher;
    private float cardRadius = 20;
    private ActivityIconCreatorBinding binding;
    private Orientation gradDirection = Orientation.BOTTOM_TOP;
    private int bgClr = 0xffffff;
    private int badgeClr = 0x000000;
    private int txtClr = 0x000000;
    private int badgeTxtClr = 0xffffff;
    private int gradClr0 = 0xffffff;
    private int gradClr1 = 0x000000;
    private int imgColor = 0xffffff;
    private int patternColor = 0xffffff;
    private Texture texture = Texture.SEQUENCE;
    private String sc_id;
    private String iconFilePath;
    private String texturesFilePath;
    private Bitmap appIconBitmap;
    private IconExportViewModel exportModel;

    private Bitmap captureAppIco(View view) {
        Bitmap bitmap =
                Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);

        Canvas canvas = new Canvas(bitmap);

        Path path = new Path();
        RectF rect = new RectF(0, 0, view.getWidth(), view.getHeight());
        path.addRoundRect(rect, cardRadius, cardRadius, Path.Direction.CW);
        canvas.clipPath(path);
        view.draw(canvas);

        return bitmap;
    }

    private Bitmap captureForeground(
            View view, boolean score, boolean pattern, View pattView, View scoreView, View bg) {
        int backgroundVisibility = bg.getVisibility();
        int scoreVisibility = scoreView.getVisibility();
        int patternVisibility = pattView.getVisibility();
        Bitmap bitmap = null;
        try {
            bg.setVisibility(View.INVISIBLE);
            if (!score) scoreView.setVisibility(View.INVISIBLE);
            if (!pattern) pattView.setVisibility(View.INVISIBLE);

            int padding = 75;
            bitmap =
                    Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Drawable bgDrawable = view.getBackground();
            if (bgDrawable != null) {
                bgDrawable.draw(canvas);
            } else {
                view.draw(canvas);
            }

            Bitmap paddedBitmap =
                    Bitmap.createBitmap(
                            bitmap.getWidth() + padding * 2,
                            bitmap.getHeight() + padding * 2,
                            Bitmap.Config.ARGB_8888);
            new Canvas(paddedBitmap).drawBitmap(bitmap, padding, padding, null);
            return paddedBitmap;
        } finally {
            bg.setVisibility(backgroundVisibility);
            scoreView.setVisibility(scoreVisibility);
            pattView.setVisibility(patternVisibility);
            if (bitmap != null) bitmap.recycle();
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        iconPickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() != RESULT_OK) return;
                            Uri uri = result.getData() == null ? null : result.getData().getData();
                            if (uri != null) loadIcon(uri);
                            else SketchwareUtil.toastError(getString(R.string.error_invalid_file));
                        });
        croppedIconPickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() != RESULT_OK) return;
                            Intent data = result.getData();
                            Bitmap cropped = data == null ? null : data.getParcelableExtra("data");
                            if (cropped == null) {
                                SketchwareUtil.toastError(
                                        getString(R.string.error_received_invalid_data));
                                return;
                            }
                            setIcon(cropped, null);
                        });
        texturePickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK) {
                                Uri uri =
                                        result.getData() == null
                                                ? null
                                                : result.getData().getData();
                                if (uri != null
                                        && loadCustomTexture(UriPathResolver.resolve(this, uri)))
                                    return;
                                SketchwareUtil.toastError(getString(R.string.error_invalid_file));
                            }
                            binding.textureSelect.check(texture.buttonId);
                        });
        binding = ActivityIconCreatorBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        exportModel = new ViewModelProvider(this).get(IconExportViewModel.class);
        initialize();
        exportModel
                .state()
                .observe(
                        this,
                        state -> {
                            if (state == null || isFinishing()) return;
                            binding.save.setEnabled(!state.running());
                            if (state.running()) {
                                showLoadingDialog();
                                return;
                            }
                            dismissLoadingDialog();
                            if (state.failed()) {
                                SketchwareUtil.toastError(
                                        Helper.getResString(R.string.common_message_save_failed));
                                exportModel.clearFailure();
                            } else {
                                Intent result =
                                        new Intent(
                                                getApplicationContext(),
                                                MyProjectSettingActivity.class);
                                result.putExtra("appIco", state.launcher());
                                result.putExtra("isIconAdaptive", state.adaptive());
                                setResult(RESULT_OK, result);
                                finish();
                            }
                        });
    }

    @Override
    public void onDestroy() {
        dismissLoadingDialog();
        super.onDestroy();
    }

    private void initialize() {
        setSupportActionBar(binding.toolbar);
        Objects.requireNonNull(getSupportActionBar()).setDisplayHomeAsUpEnabled(true);
        sc_id = getIntent().getStringExtra("sc_id");

        binding.appIcoBadge.setVisibility(View.GONE);
        binding.linearGrad.setVisibility(View.GONE);
        binding.appIcoScore.setVisibility(View.GONE);
        binding.textureCont.setVisibility(View.GONE);
        binding.appIcoTexture.setVisibility(View.GONE);

        binding.toolbar.setNavigationOnClickListener(
                _v -> getOnBackPressedDispatcher().onBackPressed());

        binding.cancel.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        binding.scoreCheck.setOnCheckedChangeListener(
                (button, checked) ->
                        binding.appIcoScore.setVisibility(checked ? View.VISIBLE : View.GONE));
        binding.textureCheck.setOnCheckedChangeListener(
                (button, checked) -> {
                    int visibility = checked ? View.VISIBLE : View.GONE;
                    binding.appIcoTexture.setVisibility(visibility);
                    binding.textureCont.setVisibility(visibility);
                    UI.animateLayoutChanges(binding.getRoot());
                });

        binding.appIcoItems.setOnClickListener(v -> showCustomIconOptions());

        binding.save.setOnClickListener(v -> exportIcon());

        binding.bgType.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (!isChecked) return;
                    boolean gradient = checkedId == R.id.bg_gradient;
                    binding.linearClr.setVisibility(gradient ? View.GONE : View.VISIBLE);
                    binding.linearGrad.setVisibility(gradient ? View.VISIBLE : View.GONE);
                    updateBackground();
                    UI.animateLayoutChanges(binding.getRoot());
                });

        binding.textureSelect.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (!isChecked || checkedId == Texture.CUSTOM.buttonId) return;
                    for (Texture option : Texture.values()) {
                        if (option.buttonId == checkedId) {
                            texture = option;
                            texturesFilePath = null;
                            binding.appIcoTexture.setPatternFromRes(option.pattern);
                            break;
                        }
                    }
                });

        binding.texture4.setOnClickListener(view -> pickCustomIcon(texturePickerLauncher));

        binding.cornersSlider.addOnChangeListener(
                (slider, value, fromUser) -> {
                    binding.appIcoCard.setRadius(value);
                    cardRadius = value;
                });

        binding.imgSizeSlider.addOnChangeListener(
                (slider, value, fromUser) -> scaleView(binding.appIcoImg, (int) value));

        binding.imgVerticalSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoImg.setTranslationY(value));

        binding.imgHorizontalSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoImg.setTranslationX(value));

        binding.txtSizeSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoText.setTextSize(value));

        binding.txtVerticalSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoText.setTranslationY(value));

        binding.txtHorizontalSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoText.setTranslationX(value));

        binding.textureAlphaSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoTexture.setOpacity((int) value));

        binding.textureScaleSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoTexture.setScale(value, value));

        binding.textureRotationSlider.addOnChangeListener(
                (slider, value, fromUser) -> binding.appIcoTexture.setRotation(value));

        binding.chipGroup.setOnCheckedStateChangeListener(
                (group, checkedIds) -> {
                    if (checkedIds.isEmpty()) return;
                    gradDirection =
                            GRADIENT_DIRECTIONS.getOrDefault(checkedIds.get(0), gradDirection);
                    updateBackground();
                });

        binding.textValueInput.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (s.length() == 0) {
                            binding.appIcoText.setVisibility(View.GONE);
                        } else {
                            binding.appIcoText.setVisibility(View.VISIBLE);
                            binding.appIcoText.setText(s);
                        }
                        UI.animateLayoutChanges(binding.getRoot());
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });

        binding.badgeValueInput.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (s.length() == 0) {
                            binding.appIcoBadge.setVisibility(View.GONE);
                        } else {
                            binding.appIcoBadge.setVisibility(View.VISIBLE);
                            binding.badgeText.setText(s);
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
        loadSavedData();
    }

    private record IconSource(String path, Bitmap bitmap) {}

    private void loadIcon(Uri uri) {
        setIconLoading(true);
        BackgroundTasks.callIoIfAlive(
                TaskHost.of(this),
                "Load icon",
                () -> {
                    String path = UriPathResolver.resolve(this, uri);
                    Bitmap bitmap =
                            path == null
                                    ? null
                                    : BitmapUtil.decodeUprightBitmap(path, PREVIEW_SIZE_PX);
                    if (bitmap == null) throw new IOException("Cannot decode icon");
                    return new IconSource(path, bitmap);
                },
                icon -> {
                    setIcon(icon.bitmap(), icon.path());
                    setIconLoading(false);
                },
                error -> {
                    setIconLoading(false);
                    SketchwareUtil.toastError(getString(R.string.error_invalid_file));
                });
    }

    private void setIconLoading(boolean loading) {
        binding.appIcoItems.setEnabled(!loading);
        binding.save.setEnabled(!loading && !exportModel.isRunning());
    }

    private void setIcon(Bitmap icon, String path) {
        iconFilePath = path;
        appIconBitmap = path == null ? icon : null;
        if (icon == null) binding.appIcoImg.setBackgroundResource(R.drawable.default_image);
        else binding.appIcoImg.setBackground(new BitmapDrawable(getResources(), icon));
        applyIconColor(imgColor);
    }

    private void applyIconColor(int color) {
        imgColor = color;
        binding.appIcoImg
                .getBackground()
                .mutate()
                .setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_ATOP));
        binding.imgColorPreview.setBackgroundColor(color);
    }

    private boolean loadCustomTexture(String path) {
        if (path == null) return false;
        Bitmap texture = BitmapUtil.decodeUprightBitmap(path, PREVIEW_SIZE_PX);
        if (texture == null) return false;
        texturesFilePath = path;
        binding.appIcoTexture.setPattern(texture);
        this.texture = Texture.CUSTOM;
        return true;
    }

    private void updateBackground() {
        if (binding.bgGradient.isChecked()) {
            binding.appIcoBg.setBackground(
                    new GradientDrawable(gradDirection, new int[] {gradClr0, gradClr1}));
        } else {
            binding.appIcoBg.setBackgroundColor(bgClr);
        }
    }

    private void bindColors(Map<String, Object> settings) {
        bindColorPicker(
                binding.colorPreviewCard,
                settings.get("background_color"),
                () -> bgClr,
                color -> {
                    bgClr = color;
                    binding.colorPreview.setBackgroundColor(color);
                    updateBackground();
                });
        bindColorPicker(
                binding.gradColorPreviewCard,
                settings.get("gradient_color1"),
                () -> gradClr0,
                color -> {
                    gradClr0 = color;
                    binding.gradColorPreview.setBackgroundColor(color);
                    updateBackground();
                });
        bindColorPicker(
                binding.gradColorPreviewCard2,
                settings.get("gradient_color2"),
                () -> gradClr1,
                color -> {
                    gradClr1 = color;
                    binding.gradColorPreview2.setBackgroundColor(color);
                    updateBackground();
                });
        bindColorPicker(
                binding.txtColorPreviewCard,
                settings.get("text_color"),
                () -> txtClr,
                color -> {
                    txtClr = color;
                    binding.appIcoText.setTextColor(color);
                    binding.txtColorPreview.setBackgroundColor(color);
                });
        bindColorPicker(
                binding.badgeTxtColorPreviewCard,
                settings.get("badge_text_color"),
                () -> badgeTxtClr,
                color -> {
                    badgeTxtClr = color;
                    binding.badgeText.setTextColor(color);
                    binding.badgeTxtColorPreview.setBackgroundColor(color);
                });
        bindColorPicker(
                binding.badgeBgColorPreviewCard,
                settings.get("badge_bg_color"),
                () -> badgeClr,
                color -> {
                    badgeClr = color;
                    binding.appIcoBadge.setBackgroundColor(color);
                    binding.badgeBgColorPreview.setBackgroundColor(color);
                });
        bindColorPicker(
                binding.imgColorPreviewCard,
                settings.get("icon_color_filter"),
                () -> imgColor,
                this::applyIconColor);
        bindColorPicker(
                binding.patternColorPreviewCard,
                settings.get("texture_color"),
                () -> patternColor,
                color -> {
                    patternColor = color;
                    binding.appIcoTexture.setColor(color);
                    binding.patternColorPreview.setBackgroundColor(color);
                });
    }

    private void bindColorPicker(
            View anchor, Object saved, IntSupplier currentColor, IntConsumer setColor) {
        if (saved instanceof Number color) setColor.accept(color.intValue());
        anchor.setOnClickListener(
                view -> {
                    var picker = new ColorPickerDialog(this, currentColor.getAsInt(), true, false);
                    picker.setColorPickerCallback(
                            new ColorPickerDialog.OnColorPickedListener() {
                                @Override
                                public void onColorPicked(int color) {
                                    setColor.accept(color);
                                }

                                @Override
                                public void onResourceColorPicked(String resourceName, int color) {}
                            });
                    picker.showAtLocation(view, Gravity.CENTER, 0, 0);
                });
    }

    private void scaleView(View v, int sizePx) {
        v.getLayoutParams().height = sizePx;
        v.getLayoutParams().width = sizePx;
        v.requestLayout();
    }

    private File getCustomIcon() {
        return new File(SketchwarePaths.getIconsPath(), sc_id + "/icon.png");
    }

    private void pickCustomIcon(ActivityResultLauncher<Intent> launcher) {
        Uri uri =
                FileProvider.getUriForFile(
                        getApplicationContext(),
                        getApplicationContext().getPackageName() + ".provider",
                        getCustomIcon());

        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
        intent.putExtra("output", uri);
        intent.putExtra("outputFormat", Bitmap.CompressFormat.PNG.toString());
        intent.putExtra("return-data", true);
        launcher.launch(
                Intent.createChooser(intent, Helper.getResString(R.string.common_word_choose)));
    }

    private void pickAndCropCustomIcon() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        Context applicationContext = getApplicationContext();
        Uri uri =
                FileProvider.getUriForFile(
                        applicationContext,
                        getApplicationContext().getPackageName() + ".provider",
                        getCustomIcon());
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);

        intent.setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
        intent.putExtra("crop", "true");
        intent.putExtra("aspectX", 1);
        intent.putExtra("aspectY", 1);
        intent.putExtra("outputX", PREVIEW_SIZE_PX);
        intent.putExtra("outputY", PREVIEW_SIZE_PX);
        intent.putExtra("scale", true);
        intent.putExtra("output", uri);
        intent.putExtra("outputFormat", Bitmap.CompressFormat.PNG.toString());
        intent.putExtra("return-data", true);
        croppedIconPickerLauncher.launch(
                Intent.createChooser(intent, Helper.getResString(R.string.common_word_choose)));
    }

    private void showCustomIconOptions() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(this);
        builder.setTitle(
                Helper.getResString(R.string.myprojects_settings_context_menu_title_choose));
        builder.setItems(
                new String[] {
                    Helper.getResString(
                            R.string.myprojects_settings_context_menu_title_choose_gallery),
                    Helper.getResString(
                            R.string
                                    .myprojects_settings_context_menu_title_choose_gallery_with_crop),
                    Helper.getResString(
                            R.string.myprojects_settings_context_menu_title_choose_gallery_default)
                },
                (dialog, which) -> {
                    switch (which) {
                        case 0 -> pickCustomIcon(iconPickerLauncher);
                        case 1 -> pickAndCropCustomIcon();
                        case 2 -> setIcon(null, null);
                    }
                });
        AlertDialog create = builder.create();
        create.setCanceledOnTouchOutside(true);
        create.show();
    }

    private void exportIcon() {
        if (exportModel.isRunning()) return;
        Map<String, Bitmap> layers = new LinkedHashMap<>();
        Bitmap croppedIcon = null;
        IconExport.Snapshot snapshot;
        try {
            // View drawing and state capture must finish on the main thread before queuing work.
            boolean adaptive = binding.adaptiveCheck.isChecked();
            Map<String, Object> settings = captureSettings();
            layers.put("ic_launcher.png", captureAppIco(binding.appIcoCard));
            if (adaptive) {
                layers.put(
                        "ic_launcher_foreground.png",
                        captureForeground(
                                binding.appIcoItems,
                                binding.scoreCheck.isChecked(),
                                binding.textureCheck.isChecked(),
                                binding.appIcoTexture,
                                binding.appIcoScore,
                                binding.appIcoBg));
                layers.put(
                        "ic_launcher_monochrome.png",
                        captureForeground(
                                binding.appIcoItems,
                                false,
                                false,
                                binding.appIcoTexture,
                                binding.appIcoScore,
                                binding.appIcoBg));
                layers.put("ic_launcher_background.png", captureAppIco(binding.appIcoBg));
            }
            if (appIconBitmap != null) {
                croppedIcon = appIconBitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (croppedIcon == null)
                    throw new IllegalStateException("Could not capture cropped icon");
            }
            snapshot =
                    new IconExport.Snapshot(
                            new File(baseDir()),
                            new File(SketchwarePaths.getIconsPath(), sc_id + "/temp_icons"),
                            getCacheDir(),
                            settings,
                            layers,
                            texturesFilePath,
                            iconFilePath,
                            croppedIcon,
                            adaptive);
        } catch (RuntimeException e) {
            for (Bitmap bitmap : layers.values()) bitmap.recycle();
            if (croppedIcon != null) croppedIcon.recycle();
            Log.e("IconCreatorActivity", "Failed to capture icon", e);
            SketchwareUtil.toastError(Helper.getResString(R.string.common_message_save_failed));
            return;
        }
        exportModel.start(TaskHost.of(this), snapshot);
    }

    private void restoreTexture(Object savedId) {
        String path = baseDir() + "texture.png";
        if (savedId instanceof Number number) {
            for (Texture option : Texture.values()) {
                if (option.savedId != number.intValue()) continue;
                if (option == Texture.CUSTOM && !loadCustomTexture(path)) return;
                binding.textureSelect.check(option.buttonId);
                return;
            }
        } else if (FileUtil.isExistFile(path) && loadCustomTexture(path)) {
            // Older projects could save a texture without recording the selection.
            binding.textureSelect.check(Texture.CUSTOM.buttonId);
        }
    }

    private Map<String, Object> captureSettings() {
        HashMap<String, Object> data = new HashMap<>();
        data.put("gradient_background_type", binding.bgGradient.isChecked());
        data.put("background_color", bgClr);
        data.put("gradient_color1", gradClr0);
        data.put("gradient_color2", gradClr1);
        data.put("gradient_direction", gradDirection);
        data.put("score_effect", binding.scoreCheck.isChecked());
        data.put("textures", binding.textureCheck.isChecked());
        data.put("selected_texture", texture.savedId);
        data.put("texture_color", patternColor);
        data.put("opacity", binding.textureAlphaSlider.getValue());
        data.put("scale", binding.textureScaleSlider.getValue());
        data.put("rotation", binding.textureRotationSlider.getValue());
        data.put("corners", binding.cornersSlider.getValue());
        data.put("custom_icon", iconFilePath != null || appIconBitmap != null);
        data.put("icon_color_filter", imgColor);
        data.put("icon_size", binding.imgSizeSlider.getValue());
        data.put("icon_vp", binding.imgVerticalSlider.getValue());
        data.put("icon_hp", binding.imgHorizontalSlider.getValue());
        data.put("text", binding.textValueInput.getText().toString());
        data.put("text_color", txtClr);
        data.put("text_size", binding.txtSizeSlider.getValue());
        data.put("text_vp", binding.txtVerticalSlider.getValue());
        data.put("text_hp", binding.txtHorizontalSlider.getValue());
        data.put("badge", binding.badgeValueInput.getText().toString());
        data.put("badge_text_color", badgeTxtClr);
        data.put("badge_bg_color", badgeClr);
        data.put("adaptive_icon", binding.adaptiveCheck.isChecked());
        return data;
    }

    private void loadSavedData() {
        Type type = new TypeToken<HashMap<String, Object>>() {}.getType();
        HashMap<String, Object> data =
                new Gson().fromJson(FileUtil.readFileIfExist(baseDir() + "data.json"), type);

        bindColors(data == null ? Map.of() : data);
        if (data == null) return;
        // Older projects only recorded the custom icon by saving its file.
        File icon = new File(baseDir(), "app_icon.png");
        if (!Boolean.FALSE.equals(data.get("custom_icon")) && icon.isFile()) {
            loadIcon(Uri.fromFile(icon));
        }

        if (data.get("gradient_background_type") instanceof Boolean state) {
            binding.bgGradient.setChecked(state);
        }
        if (data.get("gradient_direction") instanceof String direction) {
            GRADIENT_DIRECTIONS.forEach(
                    (chip, orientation) -> {
                        if (orientation.name().equals(direction)) binding.chipGroup.check(chip);
                    });
        }
        if (data.get("score_effect") instanceof Boolean value) {
            binding.scoreCheck.setChecked(value);
        }
        if (data.get("textures") instanceof Boolean value) {
            binding.textureCheck.setChecked(value);
        }
        restoreTexture(data.get("selected_texture"));
        if (data.get("opacity") instanceof Double value) {
            binding.textureAlphaSlider.setValue(value.floatValue());
        }
        if (data.get("scale") instanceof Double value) {
            binding.textureScaleSlider.setValue(value.floatValue());
        }
        if (data.get("rotation") instanceof Double value) {
            binding.textureRotationSlider.setValue(value.floatValue());
        }
        if (data.get("corners") instanceof Double value) {
            binding.cornersSlider.setValue(value.floatValue());
        }
        if (data.get("icon_size") instanceof Double value) {
            binding.imgSizeSlider.setValue(value.floatValue());
        }
        if (data.get("icon_vp") instanceof Double value) {
            binding.imgVerticalSlider.setValue(value.floatValue());
        }
        if (data.get("icon_hp") instanceof Double value) {
            binding.imgHorizontalSlider.setValue(value.floatValue());
        }
        if (data.get("text") instanceof String value) {
            binding.textValueInput.setText(value);
        }
        if (data.get("text_size") instanceof Double value) {
            binding.txtSizeSlider.setValue(value.floatValue());
        }
        if (data.get("text_vp") instanceof Double value) {
            binding.txtVerticalSlider.setValue(value.floatValue());
        }
        if (data.get("text_hp") instanceof Double value) {
            binding.txtHorizontalSlider.setValue(value.floatValue());
        }
        if (data.get("badge") instanceof String value) {
            binding.badgeValueInput.setText(value);
        }
        if (data.get("adaptive_icon") instanceof Boolean value) {
            binding.adaptiveCheck.setChecked(value);
        }

        updateBackground();
    }

    private String baseDir() {
        return SketchwarePaths.getDataPath(sc_id)
                + File.separator
                + "files"
                + File.separator
                + "app-icon"
                + File.separator;
    }
}
