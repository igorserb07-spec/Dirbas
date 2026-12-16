package io.github.Is.Dirbas

/** Keep local records; skip unchanged copies; preserve both variants if they differ. */
internal fun mergeRestoredLists(
    current: List<StoredList>,
    incoming: List<StoredList>
): List<StoredList> {
    val result = current.toMutableList()
    val known = current.mapTo(hashSetOf()) { it.copy(id = 0) }
    val ids = current.mapTo(hashSetOf()) { it.id }
    var next = 1
    for (list in incoming) {
        if (!known.add(list.copy(id = 0))) continue
        val id = if (ids.add(list.id)) list.id else {
            while (next in ids) next++
            ids.add(next)
            next++
            next - 1
        }
        result.add(list.copy(id = id))
    }
    return result
}
