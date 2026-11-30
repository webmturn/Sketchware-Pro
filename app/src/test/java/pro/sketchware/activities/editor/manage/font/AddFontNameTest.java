package pro.sketchware.activities.editor.manage.font;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AddFontNameTest {
    @Test
    public void removesOnlyTheExtensionAndKeepsTheFirstLetter() {
        assertEquals("font", AddFontActivity.suggestedFontName("font.ttf"));
        assertEquals("newttf", AddFontActivity.suggestedFontName("newttf.otf"));
        assertEquals("roboto_regular", AddFontActivity.suggestedFontName("Roboto-Regular.TTF"));
    }

    @Test
    public void suggestsAnEditableNameWhenTheBasenameCannotBeUsedDirectly() {
        assertEquals("font_9pt", AddFontActivity.suggestedFontName("9pt.ttf"));
        assertEquals("font_a", AddFontActivity.suggestedFontName("a.otf"));
        assertEquals("font", AddFontActivity.suggestedFontName("字体.ttf"));
    }
}
