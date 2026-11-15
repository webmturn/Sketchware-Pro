/**
 * Internal infrastructure for editor subsystems.
 *
 * <p>This package holds shared building blocks used <em>inside</em> specific editor features (code
 * editor and syntax highlighter).
 *
 * <h2>Boundary vs other packages</h2>
 *
 * <ul>
 *   <li>{@code pro.sketchware.lib} (this package) — editor-feature-internal scaffolding. Examples:
 *       {@code code_editor/CodeEditorPreferences} and {@code highlighter/SyntaxScheme}.
 *   <li>{@link pro.sketchware.widgets} — general-purpose widgets that can be referenced directly by
 *       FQN tag in {@code res/layout/*.xml} (e.g. {@code CircleImageView}, {@code
 *       EasyDeleteEditText}). Concrete classes intended to be instantiated.
 *   <li>{@link pro.sketchware.widgets.base} — abstract base classes for widgets, intended to be
 *       extended (not instantiated directly).
 * </ul>
 *
 * <h2>When to add a class here</h2>
 *
 * Keep shared source editor and syntax highlighting helpers here.
 */
package pro.sketchware.lib;
