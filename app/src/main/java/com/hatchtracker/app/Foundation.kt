package com.hatchtracker.app

enum class Appearance { SYSTEM, LIGHT, DARK }
enum class StorageTarget { LOCAL, DRIVE }
enum class StorageKind { EXCEL, ATTACHMENTS }
enum class DirectoryKind { CLIENTS, MEDICINES, VACCINES }

data class StorageChoice(val target: StorageTarget = StorageTarget.LOCAL, val treeUri: String? = null) {
    val configured get() = target == StorageTarget.LOCAL || !treeUri.isNullOrBlank()
}
data class Preferences(
    val arabic: Boolean = true,
    val appearance: Appearance = Appearance.SYSTEM,
    val step: Int = 0,
    val completed: Boolean = false,
    val excel: StorageChoice = StorageChoice(),
    val attachments: StorageChoice = StorageChoice()
) {
    fun advance(): Preferences = if (step >= 5) copy(completed = true) else copy(step = step + 1)
    fun withStorage(kind: StorageKind, value: StorageChoice): Preferences =
        if (kind == StorageKind.EXCEL) copy(excel = value) else copy(attachments = value)
}

data class DirectoryEntry(val id: String, val name: String)
