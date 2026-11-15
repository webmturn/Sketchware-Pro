package pro.sketchware.activities.editor.code;

import static pro.sketchware.util.GsonUtils.getGson;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.content.res.AppCompatResources;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.JsonParseException;
import io.github.rosemoe.sora.langs.java.JavaLanguage;
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme;
import io.github.rosemoe.sora.text.Content;
import io.github.rosemoe.sora.widget.CodeEditor;
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula;
import io.github.rosemoe.sora.widget.schemes.SchemeVS2019;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.preview.LayoutPreviewActivity;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.codegen.ComponentCodeGenerator;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.CodeEditorHsBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.ThemeUtils;
import pro.sketchware.util.UI;
import pro.sketchware.util.XmlUtil;

public class SrcCodeEditor extends BaseAppCompatActivity {
    public static final String FLAG_FROM_ANDROID_MANIFEST = "from_android_manifest";
    public static int languageId;
    private CodeEditorPreferences editorPrefs;
    private String beforeContent = "";
    private CodeEditorHsBinding binding;
    private boolean fromAndroidManifest;
    private String scId;
    private String activityName;
    private static final ExecutorService XML_FORMATTER =
            BackgroundTasks.createSingleThreadExecutor("Sketchware-XmlFormat");
    private Future<?> xmlFormatTask;
    private long xmlFormatGeneration;

    private record XmlFormatRequest(
            WeakReference<SrcCodeEditor> owner,
            WeakReference<Content> document,
            long version,
            long generation) {}

    private void formatXmlAsync() {
        if (xmlFormatTask != null) xmlFormatTask.cancel(true);
        Content document = binding.editor.getText();
        String source = document.toString();
        XmlFormatRequest request =
                new XmlFormatRequest(
                        new WeakReference<>(this),
                        new WeakReference<>(document),
                        document.getDocumentVersion(),
                        ++xmlFormatGeneration);
        boolean omitHeader = getIntent().hasExtra("disableHeader");
        binding.toolbar.getMenu().findItem(MENU_PRETTY_PRINT).setEnabled(false);
        xmlFormatTask = XML_FORMATTER.submit(() -> computeXmlFormat(request, source, omitHeader));
    }

    private static void computeXmlFormat(
            XmlFormatRequest request, String source, boolean omitHeader) {
        Intent options = omitHeader ? new Intent().putExtra("disableHeader", true) : null;
        String result = prettifyXml(source, 4, options);
        if (Thread.currentThread().isInterrupted()) return;
        BackgroundTasks.postMain(
                () -> {
                    SrcCodeEditor owner = request.owner().get();
                    if (owner == null
                            || owner.isFinishing()
                            || owner.isDestroyed()
                            || owner.binding == null
                            || owner.xmlFormatGeneration != request.generation()) return;
                    owner.xmlFormatTask = null;
                    owner.binding.toolbar.getMenu().findItem(MENU_PRETTY_PRINT).setEnabled(true);
                    Content current = owner.binding.editor.getText();
                    // setText can replace the Content object with an equal version number.
                    if (current != request.document().get()
                            || current.getDocumentVersion() != request.version()) return;
                    if (result != null) owner.binding.editor.setText(result);
                    else
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_format_xml_failed),
                                Toast.LENGTH_LONG);
                });
    }

    @Override
    public void onDestroy() {
        xmlFormatGeneration++;
        if (xmlFormatTask != null) xmlFormatTask.cancel(true);
        xmlFormatTask = null;
        binding = null;
        super.onDestroy();
    }

    public static void selectTheme(CodeEditor ed, int which) {
        CodeEditorPreferences.applyTheme(ed, which);
    }

    public static void selectLanguage(CodeEditor ed, int which) {
        switch (which) {
            default:
            case 0:
                ed.setEditorLanguage(new JavaLanguage());
                languageId = 0;
                break;

            case 1:
                ed.setEditorLanguage(
                        CodeEditorLanguages.loadTextMateLanguage(
                                CodeEditorLanguages.SCOPE_NAME_KOTLIN));
                languageId = 1;
                break;

            case 2:
                ed.setEditorLanguage(
                        CodeEditorLanguages.loadTextMateLanguage(
                                CodeEditorLanguages.SCOPE_NAME_XML));
                languageId = 2;
                break;
        }
    }

    public static String prettifyXml(String xml, int indentAmount, Intent extras) {
        if (xml == null || xml.trim().isEmpty()) return xml;

        try {
            DocumentBuilderFactory factory = XmlUtil.newSecureDocumentBuilderFactory();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document =
                    builder.parse(
                            new InputSource(
                                    new ByteArrayInputStream(
                                            xml.getBytes(StandardCharsets.UTF_8))));
            document.normalize();

            XPath xPath = XPathFactory.newInstance().newXPath();
            NodeList nodeList =
                    (NodeList)
                            xPath.evaluate(
                                    "//text()[normalize-space()='']",
                                    document,
                                    XPathConstants.NODESET);
            for (int i = 0; i < nodeList.getLength(); ++i) {
                Node node = nodeList.item(i);
                node.getParentNode().removeChild(node);
            }

            Transformer transformer = TransformerFactory.newInstance().newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty(
                    "{http://xml.apache.org/xslt}indent-amount", String.valueOf(indentAmount));

            boolean omitXmlDecl = extras != null && extras.hasExtra("disableHeader");
            if (omitXmlDecl) {
                transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            }

            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(document), new StreamResult(writer));
            String result = writer.toString();

            if (!omitXmlDecl && result.startsWith("<?xml")) {
                int endOfDecl = result.indexOf("?>");
                if (endOfDecl != -1
                        && endOfDecl + 2 < result.length()
                        && result.charAt(endOfDecl + 2) != '\n') {
                    result =
                            result.substring(0, endOfDecl + 2)
                                    + "\n"
                                    + result.substring(endOfDecl + 2);
                }
            }

            String[] lines = result.split("\n");
            StringBuilder formatted = new StringBuilder();
            for (String line : lines) {
                String trimmed = line.trim();

                if (trimmed.startsWith("<")
                        && !trimmed.startsWith("<?")
                        && !trimmed.startsWith("<!")
                        && trimmed.contains(" ")
                        && !trimmed.startsWith("</")) {

                    int indentBase = line.indexOf('<');
                    String baseIndent = " ".repeat(Math.max(0, indentBase));
                    String attrIndent = baseIndent + "    "; // 4-space attribute indent

                    boolean selfClosing = trimmed.endsWith("/>");
                    int tagEnd = trimmed.indexOf(' ');

                    if (tagEnd > 0) {
                        String tagName = trimmed.substring(1, tagEnd);
                        String attrPart =
                                trimmed.substring(tagEnd + 1).replaceAll("/?>$", "").trim();
                        String[] attrs = attrPart.split("\\s+(?=[^=]+\\=)");

                        formatted.append(baseIndent).append("<").append(tagName).append("\n");
                        for (String attr : attrs) {
                            formatted.append(attrIndent).append(attr.trim()).append("\n");
                        }

                        int lastNewline = formatted.lastIndexOf("\n");
                        if (lastNewline != -1) {
                            formatted.delete(lastNewline, formatted.length());
                        }

                        formatted.append(selfClosing ? " />" : ">").append("\n");
                    } else {
                        formatted.append(line).append("\n");
                    }
                } else {
                    formatted.append(line).append("\n");
                }
            }

            return formatted.toString().trim();

        } catch (Exception e) {
            return null;
        }
    }

    /** Adds a specified amount of tabs. */
    public static void appendTabs(StringBuilder code, int tabAmount) {
        for (int i = 0; i < tabAmount; ++i) {
            code.append('\t');
        }
    }

    public static void showSwitchThemeDialog(
            Activity activity, CodeEditor codeEditor, DialogInterface.OnClickListener listener) {
        int currentTheme = CodeEditorPreferences.detectThemeIndex(codeEditor);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.code_editor_select_theme)
                .setSingleChoiceItems(CodeEditorPreferences.THEME_NAMES, currentTheme, listener)
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    public static void showSwitchLanguageDialog(
            Activity activity, CodeEditor codeEditor, DialogInterface.OnClickListener listener) {
        CharSequence[] languagesList = {"Java", "Kotlin", "XML"};

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.code_editor_select_language)
                .setSingleChoiceItems(languagesList, languageId, listener)
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        enableEdgeToEdgeNoContrast();
        super.onCreate(savedInstanceState);

        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                if (beforeContent.equals(binding.editor.getText().toString())) {
                                    finish();
                                } else {
                                    MaterialAlertDialogBuilder dialog =
                                            new MaterialAlertDialogBuilder(SrcCodeEditor.this);
                                    dialog.setIcon(R.drawable.ic_warning_96dp);
                                    dialog.setTitle(
                                            Helper.getResString(R.string.common_word_warning));
                                    dialog.setMessage(
                                            Helper.getResString(
                                                    R.string
                                                            .src_code_editor_unsaved_changes_dialog_warning_message));
                                    dialog.setPositiveButton(
                                            Helper.getResString(R.string.common_word_exit),
                                            (v, which) -> {
                                                v.dismiss();
                                                finish();
                                            });
                                    dialog.setNegativeButton(
                                            Helper.getResString(R.string.common_word_cancel), null);
                                    dialog.show();
                                }
                            }
                        });

        binding = CodeEditorHsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        fromAndroidManifest = getIntent().getBooleanExtra(FLAG_FROM_ANDROID_MANIFEST, false);
        String title = getIntent().getStringExtra("title");
        scId = getIntent().getStringExtra("sc_id");
        activityName = getIntent().getStringExtra("activity_name");

        binding.editor.setTypefaceText(EditorUtils.getTypeface(this));

        if (fromAndroidManifest) {
            String filePath = SketchwarePaths.getAndroidManifestActivitiesComponentsPath(scId);
            try {
                for (HashMap<String, Object> component : readManifestComponents(filePath)) {
                    if (component == null) continue;
                    Object name = component.get("name");
                    if (name != null && activityName.equals(name)) {
                        Object valueObj = component.get("value");
                        beforeContent = valueObj != null ? valueObj.toString() : "";
                    }
                }
            } catch (IOException | JsonParseException e) {
                SketchwareUtil.toastError(getString(R.string.manifest_attributes_read_error));
            }
        }

        if (!fromAndroidManifest)
            beforeContent = FileUtil.readFile(getIntent().getStringExtra("content"));
        binding.editor.setText(beforeContent);

        if (title != null && title.endsWith(".java")) {
            binding.editor.setEditorLanguage(new JavaLanguage());
            languageId = 0;
        } else if (title != null && title.endsWith(".kt")) {
            binding.editor.setEditorLanguage(
                    CodeEditorLanguages.loadTextMateLanguage(
                            CodeEditorLanguages.SCOPE_NAME_KOTLIN));
            binding.editor.setColorScheme(
                    CodeEditorColorSchemes.loadTextMateColorScheme(
                            CodeEditorColorSchemes.THEME_DRACULA));
            languageId = 1;
        } else if (title != null && title.endsWith(".xml")) {
            binding.editor.setEditorLanguage(
                    CodeEditorLanguages.loadTextMateLanguage(CodeEditorLanguages.SCOPE_NAME_XML));
            if (ThemeUtils.isDarkThemeEnabled(getApplicationContext())) {
                binding.editor.setColorScheme(
                        CodeEditorColorSchemes.loadTextMateColorScheme(
                                CodeEditorColorSchemes.THEME_DRACULA));
            } else {
                binding.editor.setColorScheme(
                        CodeEditorColorSchemes.loadTextMateColorScheme(
                                CodeEditorColorSchemes.THEME_GITHUB));
            }
            languageId = 2;
        } else {
            if (ThemeUtils.isDarkThemeEnabled(getApplicationContext())) {
                binding.editor.setColorScheme(
                        CodeEditorColorSchemes.loadTextMateColorScheme(
                                CodeEditorColorSchemes.THEME_DRACULA));
            }
        }

        editorPrefs = new CodeEditorPreferences(this, "src");
        editorPrefs.applyToEditor(binding.editor, true);

        // Ensure dark mode always uses a dark color scheme as fallback
        if (ThemeUtils.isDarkThemeEnabled(getApplicationContext())) {
            EditorColorScheme currentScheme = binding.editor.getColorScheme();
            if (!(currentScheme instanceof TextMateColorScheme)
                    && !(currentScheme instanceof SchemeDarcula)
                    && !(currentScheme instanceof SchemeVS2019)) {
                binding.editor.setColorScheme(new SchemeDarcula());
            }
        }

        loadToolbar();

        UI.addSystemWindowInsetToPadding(binding.appBarLayout, true, true, true, false);
        UI.addSystemWindowInsetToMargin(binding.editor, true, false, true, true);
    }

    public void save() {
        String content = binding.editor.getText().toString();

        if (fromAndroidManifest) {
            String filePath = SketchwarePaths.getAndroidManifestActivitiesComponentsPath(scId);
            ArrayList<HashMap<String, Object>> activitiesComponents;
            try {
                activitiesComponents = readManifestComponents(filePath);
            } catch (IOException | JsonParseException e) {
                SketchwareUtil.toastError(getString(R.string.manifest_attributes_read_error));
                return;
            }
            HashMap<String, Object> current = null;
            for (HashMap<String, Object> component : activitiesComponents) {
                if (component != null && activityName.equals(component.get("name"))) {
                    current = component;
                    break;
                }
            }
            if (current == null) {
                HashMap<String, Object> map = new HashMap<>();
                map.put("name", activityName);
                activitiesComponents.add(map);
                current = map;
            }
            current.put("value", content);
            FileUtil.writeFile(filePath, getGson().toJson(activitiesComponents));
        } else FileUtil.writeFile(getIntent().getStringExtra("content"), content);

        beforeContent = content;
        SketchwareUtil.toast(Helper.getResString(R.string.common_word_saved));
    }

    private ArrayList<HashMap<String, Object>> readManifestComponents(String filePath)
            throws IOException {
        String json;
        try {
            json = new String(Files.readAllBytes(Paths.get(filePath)), StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return new ArrayList<>();
        }
        ArrayList<HashMap<String, Object>> components =
                getGson().fromJson(json, Helper.TYPE_MAP_LIST);
        return components != null ? components : new ArrayList<>();
    }

    private static final int MENU_UNDO = 1,
            MENU_REDO = 2,
            MENU_SAVE = 3,
            MENU_LAYOUT_PREVIEW = 4,
            MENU_FIND_REPLACE = 5,
            MENU_WORD_WRAP = 6,
            MENU_PRETTY_PRINT = 7,
            MENU_SELECT_LANGUAGE = 8,
            MENU_SELECT_THEME = 9,
            MENU_AUTO_COMPLETE = 10,
            MENU_AUTO_COMPLETE_SYMBOL_PAIR = 11,
            MENU_FONT_SIZE = 12,
            MENU_LINE_NUMBERS = 13,
            MENU_STICKY_SCROLL = 14;

    private void loadToolbar() {
        {
            String title = getIntent().getStringExtra("title");
            binding.toolbar.setTitle(title);
            Menu toolbarMenu = binding.toolbar.getMenu();
            toolbarMenu.clear();
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_UNDO,
                            Menu.NONE,
                            Helper.getResString(R.string.code_editor_menu_undo))
                    .setIcon(AppCompatResources.getDrawable(this, R.drawable.ic_mtrl_undo))
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_REDO,
                            Menu.NONE,
                            Helper.getResString(R.string.code_editor_menu_redo))
                    .setIcon(AppCompatResources.getDrawable(this, R.drawable.ic_mtrl_redo))
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_SAVE,
                            Menu.NONE,
                            Helper.getResString(R.string.common_word_save))
                    .setIcon(AppCompatResources.getDrawable(this, R.drawable.ic_mtrl_save))
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
            if (isFileInLayoutFolder() && getIntent().hasExtra("sc_id")) {
                toolbarMenu.add(
                        Menu.NONE,
                        MENU_LAYOUT_PREVIEW,
                        Menu.NONE,
                        Helper.getResString(R.string.code_editor_menu_layout_preview));
            }
            toolbarMenu.add(
                    Menu.NONE,
                    MENU_FIND_REPLACE,
                    Menu.NONE,
                    Helper.getResString(R.string.code_editor_menu_find_replace));
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_WORD_WRAP,
                            Menu.NONE,
                            Helper.getResString(R.string.code_editor_menu_word_wrap))
                    .setCheckable(true)
                    .setChecked(editorPrefs.getWordWrap());
            toolbarMenu.add(
                    Menu.NONE,
                    MENU_PRETTY_PRINT,
                    Menu.NONE,
                    Helper.getResString(R.string.code_editor_menu_pretty_print));
            toolbarMenu.add(
                    Menu.NONE,
                    MENU_FONT_SIZE,
                    Menu.NONE,
                    Helper.getResString(R.string.code_editor_menu_font_size));
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_LINE_NUMBERS,
                            Menu.NONE,
                            Helper.getResString(R.string.code_editor_menu_line_numbers))
                    .setCheckable(true)
                    .setChecked(editorPrefs.getLineNumbers());
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_STICKY_SCROLL,
                            Menu.NONE,
                            Helper.getResString(R.string.code_editor_menu_sticky_scroll))
                    .setCheckable(true)
                    .setChecked(editorPrefs.getStickyScroll());
            toolbarMenu.add(
                    Menu.NONE,
                    MENU_SELECT_LANGUAGE,
                    Menu.NONE,
                    Helper.getResString(R.string.code_editor_select_language));
            toolbarMenu.add(
                    Menu.NONE,
                    MENU_SELECT_THEME,
                    Menu.NONE,
                    Helper.getResString(R.string.code_editor_select_theme));
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_AUTO_COMPLETE,
                            Menu.NONE,
                            Helper.getResString(R.string.code_editor_menu_auto_complete))
                    .setCheckable(true)
                    .setChecked(editorPrefs.getAutoComplete());
            toolbarMenu
                    .add(
                            Menu.NONE,
                            MENU_AUTO_COMPLETE_SYMBOL_PAIR,
                            Menu.NONE,
                            Helper.getResString(
                                    R.string.code_editor_menu_auto_complete_symbol_pair))
                    .setCheckable(true)
                    .setChecked(editorPrefs.getSymbolPair());

            binding.toolbar.setOnMenuItemClickListener(
                    item -> {
                        switch (item.getItemId()) {
                            case MENU_UNDO:
                                binding.editor.undo();
                                break;

                            case MENU_REDO:
                                binding.editor.redo();
                                break;

                            case MENU_SAVE:
                                save();
                                break;

                            case MENU_PRETTY_PRINT:
                                if (getIntent().hasExtra("java")) {
                                    StringBuilder b = new StringBuilder();

                                    for (String line :
                                            binding.editor.getText().toString().split("\n")) {
                                        String trims = (line + "X").trim();
                                        trims = trims.substring(0, trims.length() - 1);

                                        b.append(trims);
                                        b.append("\n");
                                    }

                                    boolean err = false;
                                    String ss = b.toString();

                                    try {
                                        ss = ComponentCodeGenerator.formatCode(ss, true);
                                    } catch (Exception e) {
                                        err = true;
                                        SketchwareUtil.toastError(
                                                Helper.getResString(
                                                        R.string.error_incorrect_parentheses));
                                    }

                                    if (!err) binding.editor.setText(ss);

                                } else if (getIntent().hasExtra("xml")) {
                                    formatXmlAsync();
                                } else {
                                    SketchwareUtil.toast(
                                            Helper.getResString(
                                                    R.string.toast_only_java_xml_format));
                                }
                                break;

                            case MENU_SELECT_LANGUAGE:
                                showSwitchLanguageDialog(
                                        this,
                                        binding.editor,
                                        (dialog, which) -> {
                                            selectLanguage(binding.editor, which);
                                            dialog.dismiss();
                                        });
                                break;

                            case MENU_FIND_REPLACE:
                                binding.editor.getSearcher().stopSearch();
                                binding.editor.beginSearchMode();
                                break;

                            case MENU_SELECT_THEME:
                                editorPrefs.showThemeDialog(SrcCodeEditor.this, binding.editor);
                                break;

                            case MENU_WORD_WRAP:
                                item.setChecked(!item.isChecked());
                                binding.editor.setWordwrap(item.isChecked());
                                editorPrefs.setWordWrap(item.isChecked());
                                break;

                            case MENU_FONT_SIZE:
                                editorPrefs.showFontSizeDialog(
                                        SrcCodeEditor.this, binding.editor, null);
                                break;

                            case MENU_LINE_NUMBERS:
                                item.setChecked(!item.isChecked());
                                binding.editor.setLineNumberEnabled(item.isChecked());
                                editorPrefs.setLineNumbers(item.isChecked());
                                break;

                            case MENU_STICKY_SCROLL:
                                item.setChecked(!item.isChecked());
                                binding.editor.getProps().stickyScroll = item.isChecked();
                                binding.editor.invalidate();
                                editorPrefs.setStickyScroll(item.isChecked());
                                break;

                            case MENU_AUTO_COMPLETE_SYMBOL_PAIR:
                                item.setChecked(!item.isChecked());
                                binding.editor.getProps().symbolPairAutoCompletion =
                                        item.isChecked();
                                editorPrefs.setSymbolPair(item.isChecked());
                                break;

                            case MENU_AUTO_COMPLETE:
                                item.setChecked(!item.isChecked());
                                binding.editor
                                        .getComponent(EditorAutoCompletion.class)
                                        .setEnabled(item.isChecked());
                                editorPrefs.setAutoComplete(item.isChecked());
                                break;

                            case MENU_LAYOUT_PREVIEW:
                                toLayoutPreview();
                                break;

                            default:
                                return false;
                        }
                        return true;
                    });
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        editorPrefs.saveTextSizeFromEditor(
                binding.editor, getResources().getDisplayMetrics().scaledDensity);
    }

    private boolean isFileInLayoutFolder() {
        String content = getIntent().getStringExtra("content");
        if (content != null) {
            File file = new File(content);
            if (content.contains("/resource/layout/")) {
                String layoutFolder = file.getParent();
                return layoutFolder != null && layoutFolder.endsWith("/resource/layout");
            }
        }
        return false;
    }

    private void toLayoutPreview() {
        Intent intent = new Intent(getApplicationContext(), LayoutPreviewActivity.class);
        intent.putExtras(getIntent());
        intent.putExtra("xml", binding.editor.getText().toString());
        startActivity(intent);
    }
}
