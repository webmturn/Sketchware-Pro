package pro.sketchware.core.build

import org.w3c.dom.Node
import pro.sketchware.util.XmlUtil
import java.io.File
import java.io.IOException
import java.io.InputStream

class ViewBindingBuilder(private val packageName: String) {
    private val bindingPackageName = "$packageName.databinding"

    fun generateBindings(inputFiles: List<File>, outputDir: File) {
        val layouts = mutableMapOf<String, File>()
        for (file in inputFiles) {
            val name = generateFileNameForLayout(file.nameWithoutExtension)
            val previous = layouts.put(name, file)
            if (previous != null) {
                throw IOException("ViewBinding: ${previous.name} and ${file.name} both generate $name.java")
            }
        }
        for ((name, file) in layouts) {
            val code = file.inputStream().use { generateBindingForLayout(file.nameWithoutExtension, it) }
            File(outputDir, "$name.java").writeText(code)
        }
    }

    fun generateBindingForLayout(layoutName: String, xml: String): String =
        generateBindingForLayout(layoutName, xml.byteInputStream())

    private fun generateBindingForLayout(layoutName: String, input: InputStream): String {
        val name = generateFileNameForLayout(layoutName)
        val parser = XmlUtil.newSecureDocumentBuilderFactory().newDocumentBuilder()
        val root = parser.parse(input).documentElement
        val rootView = getTopLevelView(root)
        val children = mutableListOf<View>()
        parseChildren(root, children)
        val (includes, widgets) = children.partition { it.isInclude }
        val views = widgets + includes

        return """
// Generated file. Do not modify.
package $bindingPackageName;

import $packageName.R;
${generateImports(views, rootView)}

public final class $name {
    public final ${rootView.type} ${rootView.name};
${views.joinToString("\n") { "    public final ${it.type} ${it.name};" }}

    private $name(${rootView.type} ${rootView.name}${
            if (views.isNotEmpty()) views.joinToString(
                prefix = ", "
            ) { "${it.type} ${it.name}" } else ""
        }) {
        this.${rootView.name} = ${rootView.name};
${views.joinToString("\n") { "        this.${it.name} = ${it.name};" }}
    }

    public ${rootView.type} getRoot() {
        return ${rootView.name};
    }

    public static $name inflate(LayoutInflater inflater) {
        return inflate(inflater, null, false);
    }

    public static $name inflate(LayoutInflater inflater, ViewGroup parent, boolean attachToParent) {
        View root = inflater.inflate(R.layout.$layoutName, parent, false);
        if (attachToParent) parent.addView(root);
        return bind(root);
    }

    public static $name bind(View view) {
        ${rootView.type} ${rootView.name} = (${rootView.type}) view;
${
            if (views.isNotEmpty()) {
                """${
                    widgets.joinToString("\n") { "        ${it.type} ${it.name} = findChildViewById(view, R.id.${it.id});" }
                }
${
                    includes.joinToString("\n") { "        ${it.type} ${it.name} = ${it.fullType}.bind(findChildViewById(view, R.id.${it.id}));" }
                }
        if (${views.joinToString(" || ") { "${it.name} == null" }}) {
             throw new IllegalStateException("Required views are missing");
        }"""
            } else ""
        }

        return new $name(${rootView.name}${if (views.isNotEmpty()) ", " + views.joinToString { it.name } else ""});
    }

    private static <T extends View> T findChildViewById(View rootView, int id) {
         if (rootView instanceof ViewGroup) {
              ViewGroup rootViewGroup = (ViewGroup) rootView;
              for (int i = 0; i < rootViewGroup.getChildCount(); i++) {
                   T view = rootViewGroup.getChildAt(i).findViewById(id);
                   if (view != null) return view;
              }
         }
         return null;
    }
}
        """.trimIndent()
    }

    private fun generateImports(views: List<View>, rootView: View): String {
        val copy = views.toMutableSet().filterNot {
            it.type == "View" || it.type == "ViewGroup"
        }.distinctBy { it.fullType }
        val imports = mutableSetOf(
            "import android.view.View;",
            "import android.view.LayoutInflater;",
            "import android.view.ViewGroup;",
            "import ${rootView.fullType};"
        )

        copy.forEach { imports.add("import ${it.fullType};") }

        return imports.sorted().joinToString("\n")
    }

    private fun getTopLevelView(element: Node): View {
        val fullType = resolveViewType(element)
        return View(
            fullType.substringAfterLast("."),
            fullType,
            element.attributes?.getNamedItem("android:id")?.nodeValue?.substringAfter("/")
                ?: "rootView"
        )
    }

    private fun parseChildren(parent: Node, views: MutableList<View>) {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val id = node.attributes.getNamedItem("android:id")?.nodeValue?.substringAfter("/")
            if (id != null && node.nodeName == "include") {
                val layout = node.attributes.getNamedItem("layout")?.nodeValue?.substringAfter("/")
                if (layout != null) {
                    val type = generateFileNameForLayout(layout)
                    views.add(View(type, "$bindingPackageName.$type", id, isInclude = true))
                }
            } else if (id != null) {
                val type = resolveViewType(node)
                views.add(View(type.substringAfterLast("."), type, id))
            }
            parseChildren(node, views)
        }
    }

    private fun resolveViewType(node: Node): String {
        val name = if (node.nodeName == "view") {
            node.attributes?.getNamedItem("class")?.nodeValue ?: node.nodeName
        } else node.nodeName
        return when (name) {
            "View", "ViewGroup", "ViewStub", "SurfaceView", "TextureView" -> "android.view.$name"
            "WebView" -> "android.webkit.WebView"
            else -> if (name.contains('.')) name else "android.widget.$name"
        }
    }

    data class View(
        val type: String,
        val fullType: String,
        val id: String,
        val isInclude: Boolean = false
    ) {
        val name = generateParameterFromId(id)

        override fun toString(): String {
            return "${type}(fullName='$fullType', id='$id', name='$name', isInclude=$isInclude)"
        }
    }

    companion object {
        @JvmStatic
        fun generateParameterFromId(id: String): String {
            return if (id.contains('_')) id.substringBefore('_') + id.substringAfter('_')
                .split('_')
                .joinToString("") { part -> part.replaceFirstChar { it.uppercaseChar() } } else id
        }

        @JvmStatic
        fun generateFileNameForLayout(layoutName: String): String {
            return layoutName.split('_')
                .joinToString("") { part -> part.replaceFirstChar { it.uppercaseChar() } } + "Binding"
        }
    }
}
