package io.github.Is.Dirbas

/** Keep local records; skip unchanged copies; preserve both variants if they differ. */
internal fun mergeRestoredLists(
    current: List<StoredList>,
    incoming: List<StoredList>
): List<StoredList> {
    val result = current.toMutableList()
    val known = current.mapTo(hashSetOf()) { it.copy(id = 0, progressId = null) }
    val progressIds = current.mapTo(hashSetOf()) { it.progressId ?: it.id.toString() }
    val ids = current.mapTo(hashSetOf()) { it.id }
    var next = 1
    for (list in incoming) {
        if (!known.add(list.copy(id = 0, progressId = null))) continue
        val id = if (ids.add(list.id)) list.id else {
            while (next in ids) next++
            ids.add(next)
            next++
            next - 1
        }
        val identity = list.progressId ?: list.id.toString()
        val keepIdentity = progressIds.add(identity)
        val progressId = when {
            !keepIdentity -> java.util.UUID.randomUUID().toString().also { progressIds.add(it) }
            list.progressId != null || list.id == id -> list.progressId
            else -> identity // Preserve a legacy dictionary's history even after numeric ID remapping.
        }
        result.add(list.copy(id = id, progressId = progressId))
    }
    return result
}
