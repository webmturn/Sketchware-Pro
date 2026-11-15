/**
 * General-purpose UI widgets — concrete implementations.
 *
 * <p>This package holds widget classes that are consumed by other features as concrete components,
 * typically via FQN tags in {@code res/layout/*.xml} (e.g. {@code
 * <pro.sketchware.widgets.CircleImageView .../>}) or by direct instantiation.
 *
 * <h2>Boundary vs other packages</h2>
 *
 * <ul>
 *   <li>{@code pro.sketchware.widgets} (this package) — concrete, instantiable widgets. Examples:
 *       {@code CircleImageView}, {@code EasyDeleteEditText}, {@code CustomScrollView}, {@code
 *       CustomViewPager}, {@code LoadingDialog}, {@code ColorPickerDialog}.
 *   <li>{@link pro.sketchware.widgets.base} — abstract base classes for widgets, intended to be
 *       extended (e.g. {@code BaseWidget}, {@code CollapsibleLayout}). Do not instantiate these
 *       directly.
 *   <li>{@link pro.sketchware.lib} — code editor and syntax highlighting helpers.
 * </ul>
 *
 * <h2>When to add a class here</h2>
 *
 * If the class is a reusable UI control intended to appear in layouts or be reused across features,
 * this is the right home. Keep feature-specific controls with their screen, and put abstract widget
 * base classes in {@link pro.sketchware.widgets.base}.
 */
package pro.sketchware.widgets;
