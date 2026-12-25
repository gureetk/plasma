// SPDX-License-Identifier: GPL-3.0-or-later
package ca.gureet.plasma

import java.io.DataInputStream
import java.io.File
import java.util.Properties
import javax.xml.parsers.SAXParserFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * The plain Kotlin modules (`plasma.jvm.library`) are compiled against the JDK, which has methods
 * Android got years later, and Android's lint doesn't look at them: calling one crashes Plasma on
 * every Android version without it. So this looks for them in the compiled modules, by the Android
 * SDK's own list of what came when.
 */
class OlderAndroidTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    @Test fun thePlainModulesUseNothingOlderAndroidLacks() {
        val list = apiList()
        assumeTrue("The Android SDK's api-versions.xml isn't here", list != null)
        val android = AndroidJava(list!!)
        val oldest = Regex("""const val MIN = (\d+)""").find(File(root, "build-logic/convention/src/main/kotlin/Shared.kt").readText())!!.groupValues[1].toInt()
        assertEquals("What the list says of a method that's always been there", 1.0, android.since("java/io/InputStream", "read()I"))

        val modules = root.walkTopDown()
            .onEnter { it.name !in setOf("build", "src", "build-logic") && !it.name.startsWith(".") }
            .filter { it.name == "build.gradle.kts" && it.readText().contains("id(\"plasma.jvm.library\")") }
            .mapNotNull { it.parentFile }
            .toList()
        assertTrue("No plain Kotlin modules found", modules.isNotEmpty())
        val missing = sortedSetOf<String>()
        for (module in modules) {
            val classes = File(module, "build/classes/kotlin/main").walkTopDown().filter { it.extension == "class" }.toList()
            assertTrue("${module.name} isn't compiled: is it part of the app?", classes.isNotEmpty())
            for (file in classes) {
                for ((owner, member) in javaNamesIn(file)) {
                    val since = android.since(owner, member)
                    if (since == null || since > oldest) missing += "$owner.$member, ${since?.let { "since API $it" } ?: "never"}: ${file.relativeTo(root)}"
                }
            }
        }
        assertTrue("Plasma runs from API $oldest, and Android hasn't always had these:\n${missing.joinToString("\n")}", missing.isEmpty())
    }

    /** The newest platform's list of what Android has, and since which version. */
    private fun apiList(): File? {
        val local = File(root, "local.properties").takeIf { it.exists() }?.let { file -> Properties().apply { file.inputStream().use(::load) }.getProperty("sdk.dir") }
        val sdk = local ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: return null
        return File(sdk, "platforms").listFiles().orEmpty()
            .map { File(it, "data/api-versions.xml") }
            .filter { it.exists() }
            .maxByOrNull { Regex("""android-(\d+)""").find(it.path)?.groupValues?.get(1)?.toInt() ?: 0 }
    }

    /** Java's methods and fields that a class file names, by the class they're called on. */
    private fun javaNamesIn(file: File): Set<Pair<String, String>> {
        val input = DataInputStream(file.readBytes().inputStream())
        input.skipBytes(8) // The magic number and the version.
        val text = arrayOfNulls<String>(input.readUnsignedShort())
        val first = IntArray(text.size)
        val second = IntArray(text.size)
        val members = mutableListOf<Int>()
        var i = 1
        while (i < text.size) {
            when (val tag = input.readUnsignedByte()) {
                1 -> text[i] = input.readUTF()
                3, 4 -> input.skipBytes(4)
                // A long or a double takes two places.
                5, 6 -> input.skipBytes(8).also { i++ }
                7, 8, 16, 19, 20 -> first[i] = input.readUnsignedShort()
                15 -> input.skipBytes(3)
                9, 10, 11, 12, 17, 18 -> {
                    first[i] = input.readUnsignedShort()
                    second[i] = input.readUnsignedShort()
                    if (tag <= 11) members += i
                }
                else -> error("$file has a constant of kind $tag")
            }
            i++
        }
        return members.map { member ->
            val named = second[member]
            val type = text[second[named]]!!
            text[first[first[member]]]!! to text[first[named]]!! + if (type.startsWith("(")) type else ""
        }.filter { (owner, _) ->
            // What the compiler calls for lambdas and joined strings, Android's own compiler does away with.
            (owner.startsWith("java/") || owner.startsWith("javax/")) && !owner.startsWith("java/lang/invoke/")
        }.toSet()
    }

    /** Java's classes as Android has them. */
    private class AndroidJava(list: File) {
        private class Entry(val since: Double) {
            val parents = mutableListOf<String>()
            val members = mutableMapOf<String, Double>()
        }

        private val classes = mutableMapOf<String, Entry>()

        init {
            SAXParserFactory.newInstance().newSAXParser().parse(
                list,
                object : DefaultHandler() {
                    private var current: Entry? = null

                    override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
                        val name = attributes.getValue("name") ?: return
                        val since = attributes.getValue("since")?.toDoubleOrNull()
                        when (qName) {
                            "class" -> current = if (name.startsWith("java/") || name.startsWith("javax/")) Entry(since ?: 1.0).also { classes[name] = it } else null
                            "extends", "implements" -> current?.parents?.add(name)
                            "method", "field" -> current?.let { it.members[name] = maxOf(since ?: it.since, it.since) }
                        }
                    }
                },
            )
        }

        /** The Android version [owner] has had [member] since, itself or from a class it's a kind of; null if none has. */
        fun since(owner: String, member: String): Double? {
            val entry = classes[owner] ?: return null
            entry.members[member]?.let { return it }
            return entry.parents.mapNotNull { since(it, member) }.minOrNull()?.coerceAtLeast(entry.since)
        }
    }
}
