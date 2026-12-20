/*
 * SPDX-FileCopyrightText: 2026 NewPipe contributors <https://newpipe.net>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class CheckTodoContentDescriptions : DefaultTask() {

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resDir: DirectoryProperty

    init {
        group = "verification"
        description = "Checks that no XML layout contains literal android:contentDescription=\"TODO\""
    }

    @TaskAction
    fun run() {
        val root = resDir.get().asFile
        if (!root.exists()) {
            return
        }

        val violations = mutableListOf<String>()
        val todoPattern = Regex("""android:contentDescription\s*=\s*"TODO"""")

        root.listFiles()
            ?.filter { it.isDirectory && (it.name == "layout" || it.name.startsWith("layout-")) }
            ?.sortedBy { it.name }
            ?.forEach { layoutDir ->
                layoutDir.listFiles()
                    ?.filter { it.isFile && it.extension.equals("xml", ignoreCase = true) }
                    ?.sortedBy { it.name }
                    ?.forEach { xmlFile ->
                        xmlFile.readLines().forEachIndexed { index, line ->
                            if (todoPattern.containsMatchIn(line)) {
                                violations.add(
                                    "${layoutDir.name}/${xmlFile.name}:${index + 1}: ${line.trim()}"
                                )
                            }
                        }
                    }
            }

        if (violations.isNotEmpty()) {
            error(
                "Found literal android:contentDescription=\"TODO\" in XML layouts:\n" +
                    violations.joinToString("\n")
            )
        }
    }
}
