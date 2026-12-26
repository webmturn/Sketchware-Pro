package pro.sketchware.core.codegen;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.LibraryManager;
import pro.sketchware.core.project.ProjectDataStore;

public class ViewReferenceCodeTest {
    private final ProjectDataStore data = new ProjectDataStore("test");
    private final BuildConfig config = new BuildConfig(data, new LibraryManager("test"));

    @Test
    public void bindingSwitchResolvesTheOriginalIdWithoutChangingTheBlock() {
        data.addView(
                "_drawer_main.xml", new ViewBean("item_title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW));
        var set = new BlockBean("1", "%m.textview setText %s", " ", "setText");
        set.parameters.addAll(List.of("_drawer_item_title", "Hello"));
        assertEquals("binding.drawer.itemTitle.setText(\"Hello\");", code(true, null, set));
        assertEquals("_drawer_item_title", set.parameters.get(0));
        set.parameters.set(0, "binding.drawer.itemTitle");
        assertEquals("_drawer_item_title.setText(\"Hello\");", code(false, null, set));
        assertEquals("binding.drawer.itemTitle", set.parameters.get(0));
    }

    @Test
    public void renamedPaletteFieldStillWorksInBothModes() {
        var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
        var title = new ViewBean("title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        data.addView(page.getXmlName(), title);
        var field = new BlockBean("2", title.id, "v", "TextView", "getVar");
        data.putBlocks(
                page.getJavaName(), "onCreate_initializeLogic", new ArrayList<>(List.of(field)));
        title.preId = title.id;
        title.id = "new_title";
        data.renameViewReferences(page, title);
        assertEquals("binding.newTitle", code(true, null, field));
        assertEquals("new_title", code(false, null, field));
    }

    @Test
    public void calendarInARowUsesTheRightBinding() {
        data.addView(
                "_drawer_main.xml",
                new ViewBean("start_day", ViewBean.VIEW_TYPE_WIDGET_CALENDARVIEW));
        data.addView("row.xml", new ViewBean("start_day", ViewBean.VIEW_TYPE_WIDGET_CALENDARVIEW));
        var date = new BlockBean("1", "%m.calendarview", "d", "calendarViewGetDate");
        date.parameters.add("startDay");
        assertEquals("start_day.getDate()", code(false, "row.xml", date));
        assertEquals("binding.startDay.getDate()", code(true, "row.xml", date));
        date.parameters.set(0, "_drawer_start_day");
        assertEquals(
                "MainActivity.this.binding.drawer.startDay.getDate()", code(true, "row.xml", date));
    }

    @Test
    public void nestedSpinnerCannotBorrowAPageAdapter() {
        var spinner = new ViewBean("choice", ViewBean.VIEW_TYPE_WIDGET_SPINNER);
        spinner.customView = "options";
        data.addView("main.xml", spinner);
        data.addView("_drawer_main.xml", spinner.clone());
        data.addView("row.xml", spinner.clone());
        var adapter = new BlockBean("1", "%m.spinner data %m.listMap", " ", "spnSetCustomViewData");
        adapter.parameters.addAll(List.of("choice", "items"));
        assertEquals(
                "binding.choice.setAdapter(new ChoiceAdapter(items));", code(true, null, adapter));
        assertEquals("", code(true, "row.xml", adapter));
        assertEquals("", code(false, "row.xml", adapter));
        adapter.parameters.set(0, "_drawer_choice");
        assertEquals(
                "MainActivity.this.binding.drawer.choice.setAdapter(new _drawer_choiceAdapter(items));",
                code(true, "row.xml", adapter));
    }

    @Test
    public void customExpressionsAndVariablesKeepTheirSpelling() {
        data.addView("main.xml", new ViewBean("item_title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW));
        var set = new BlockBean("1", "%m.textview setText %s", " ", "setText");
        set.parameters.addAll(List.of("holder.itemTitle", "Hi"));
        assertEquals("holder.itemTitle.setText(\"Hi\");", code(true, null, set));
        var variable = new BlockBean("2", "itemTitle", "v", "TextView", "getVar");
        set.parameters.set(0, "@2");
        assertEquals("itemTitle.setText(\"Hi\");", code(true, null, set, variable));
    }

    private String code(boolean binding, String row, BlockBean... blocks) {
        return new BlockInterpreter(
                        "MainActivity",
                        config,
                        new ArrayList<>(List.of(blocks)),
                        binding,
                        "main.xml")
                .interpretBlocks(row);
    }
}
