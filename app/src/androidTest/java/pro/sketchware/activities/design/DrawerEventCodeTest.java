package pro.sketchware.activities.design;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.ViewBeans;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.codegen.ActivityCodeGenerator;
import pro.sketchware.core.codegen.CodeContext;
import pro.sketchware.core.codegen.EventCodeGenerator;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectSettings;

@RunWith(AndroidJUnit4.class)
public class DrawerEventCodeTest {
    @Test
    public void sameIdButtonsGenerateIndependentClickListeners() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var config = new BuildConfig();
            config.sc_id = project.id;
            var settings = new ProjectSettings(project.id);
            var data = new ProjectDataStore(project.id);
            var main = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
            main.setActivityOptions(ProjectFileBean.OPTION_ACTIVITY_DRAWER);
            data.addView(
                    main.getXmlName(), new ViewBean("button1", ViewBean.VIEW_TYPE_WIDGET_BUTTON));
            data.addView(
                    main.getDrawerXmlName(),
                    new ViewBean("button1", ViewBean.VIEW_TYPE_WIDGET_BUTTON));
            addClick(data, main.getJavaName(), EventBean.EVENT_TYPE_VIEW, "fromScreen();");
            addClick(data, main.getJavaName(), EventBean.EVENT_TYPE_DRAWER_VIEW, "fromDrawer();");

            for (boolean binding : List.of(false, true)) {
                settings.setValue(
                        ProjectSettings.SETTING_ENABLE_VIEWBINDING, Boolean.toString(binding));
                var generator =
                        new EventCodeGenerator(
                                config, main, data, new CodeContext(main.getActivityName(), false));
                String screen = generator.generateViewEvents();
                String drawer = generator.generateDrawerEvents();
                assertTrue(screen, screen.startsWith(binding ? "binding.button1." : "button1."));
                assertTrue(
                        drawer,
                        drawer.startsWith(
                                binding ? "binding.drawer.button1." : "_drawer_button1."));
                assertTrue(screen, screen.contains("fromScreen();"));
                assertFalse(screen, screen.contains("fromDrawer();"));
                assertTrue(drawer, drawer.contains("fromDrawer();"));
                assertFalse(drawer, drawer.contains("fromScreen();"));
            }
        }
    }

    @Test
    public void sameIdListsBindTheirOwnRowsAndUseSeparateAdapters() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var files = ProjectDataManager.getFileManager(project.id);
            var data = ProjectDataManager.getProjectDataManager(project.id);
            var main = files.getActivityByJavaName("MainActivity.java");
            main.setActivityOptions(ProjectFileBean.OPTION_ACTIVITY_DRAWER);
            var screen = new ViewBean("item_list", ViewBean.VIEW_TYPE_WIDGET_LISTVIEW);
            var drawer = new ViewBean("item_list", ViewBean.VIEW_TYPE_WIDGET_LISTVIEW);
            var labelView = new ViewBean("label", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
            screen.parent = "root";
            drawer.parent = "root";
            labelView.parent = "root";
            files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, main.getDrawerName());
            files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "screen_row");
            files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "drawer_row");
            files.refreshNameLists();
            drawer.customView = "drawer_row";
            data.addView(main.getXmlName(), screen);
            data.addView(main.getDrawerXmlName(), drawer);
            data.addView(main.getDrawerXmlName(), labelView);
            data.addView("screen_row.xml", labelView.clone());
            data.addView("drawer_row.xml", labelView.clone());
            var card = new ViewBean("card1", ViewBeans.VIEW_TYPE_LAYOUT_CARDVIEW);
            card.parent = "root";
            data.addView("drawer_row.xml", card);
            var header = new ViewBean("screen_row", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
            header.parent = "root";
            header.convert = "include";
            data.addView("drawer_row.xml", header);
            var paths =
                    new ProjectFilePaths(
                            InstrumentationRegistry.getInstrumentation().getTargetContext(),
                            project.id);
            paths.initializeMetadata(ProjectDataManager.getLibraryManager(project.id), files, data);
            var settings = new ProjectSettings(project.id);
            String file = main.getJavaName();
            data.addListVariable(file, 3, "items");
            var screenBind =
                    new EventBean(
                            EventBean.EVENT_TYPE_VIEW, screen.type, screen.id, "onBindCustomView");
            var drawerBind =
                    new EventBean(
                            EventBean.EVENT_TYPE_DRAWER_VIEW,
                            drawer.type,
                            drawer.id,
                            "onBindCustomView");
            data.addEventBean(file, screenBind);
            data.addEventBean(file, drawerBind);
            var setTitle = new BlockBean("1", "add source %s", " ", "addSourceDirectly");
            setTitle.parameters.add("setTitle(\"screen\");");
            data.putBlocks(file, screenBind.getEventKey(), new ArrayList<>(List.of(setTitle)));
            var setLabel = new BlockBean("1", "%m.textview setText %s", " ", "setText");
            setLabel.parameters.addAll(List.of("@2", "drawer"));
            var label = new BlockBean("2", "_drawer_label", "v", "TextView", "getVar");
            data.putBlocks(
                    file, drawerBind.getEventKey(), new ArrayList<>(List.of(setLabel, label)));
            data.putBlocks(
                    file,
                    "onCreate_initializeLogic",
                    setListData("itemList", "binding.drawer.itemList"));

            for (boolean binding : List.of(false, true)) {
                settings.setValue(
                        ProjectSettings.SETTING_ENABLE_VIEWBINDING, Boolean.toString(binding));
                screen.customView = "screen_row";
                String list = binding ? "binding.itemList" : "item_list";
                String drawerList = binding ? "binding.drawer.itemList" : "_drawer_item_list";

                String source =
                        new ActivityCodeGenerator(paths.buildConfig, main, data)
                                .generateCode(false, project.id, false);
                String screenAdapter = binding ? "ItemListAdapter" : "Item_listAdapter";
                String drawerAdapter =
                        binding ? "_drawer_itemListAdapter" : "_drawer_item_listAdapter";
                String screenCall = list + ".setAdapter(new " + screenAdapter + "(items));";
                String drawerCall = drawerList + ".setAdapter(new " + drawerAdapter + "(items));";
                assertTrue(source, source.contains(screenCall));
                assertTrue(source, source.contains(drawerCall));
                if (!binding) {
                    assertTrue(source.contains("import androidx.cardview.widget.CardView;"));
                    assertTrue(source.contains("final CardView card1 ="));
                    assertFalse(source.contains("final include "));
                }
                int screenClass = source.indexOf("public class " + screenAdapter + " ");
                int drawerClass = source.indexOf("public class " + drawerAdapter + " ");
                assertTrue(source, screenClass >= 0 && drawerClass > screenClass);
                assertTrue(
                        source.substring(screenClass, drawerClass)
                                .contains("setTitle(\"screen\");"));
                String target =
                        binding ? "MainActivity.this.binding.drawer.label" : "_drawer_label";
                assertTrue(
                        source.substring(drawerClass).contains(target + ".setText(\"drawer\");"));

                screen.customView = "none";
                source =
                        new ActivityCodeGenerator(paths.buildConfig, main, data)
                                .generateCode(false, project.id, false);
                assertFalse(source.contains(screenCall));
                assertTrue(source.contains(drawerCall));
            }
        }
    }

    private static ArrayList<BlockBean> setListData(String screenId, String drawerField) {
        var first =
                new BlockBean("1", "%m.listview setData %m.listMap", " ", "listSetCustomViewData");
        first.parameters.addAll(List.of(screenId, "items"));
        first.nextBlock = 2;
        var second = new BlockBean("2", first.spec, " ", first.opCode);
        second.parameters.addAll(List.of("@3", "items"));
        var drawer = new BlockBean("3", drawerField, "v", "ListView", "getVar");
        return new ArrayList<>(List.of(first, second, drawer));
    }

    private static void addClick(ProjectDataStore data, String file, int type, String code) {
        var event = new EventBean(type, ViewBean.VIEW_TYPE_WIDGET_BUTTON, "button1", "onClick");
        var block = new BlockBean("1", "add source %s", " ", "addSourceDirectly");
        block.parameters.add(code);
        data.addEventBean(file, event);
        data.putBlocks(file, event.getEventKey(), new ArrayList<>(List.of(block)));
    }
}
