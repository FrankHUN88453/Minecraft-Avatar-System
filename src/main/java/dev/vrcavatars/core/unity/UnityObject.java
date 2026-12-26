package dev.vrcavatars.core.unity;

import java.util.Map;

/** One document of a Unity YAML file. Scalars are strings, sequences are lists, mappings are maps. */
public record UnityObject(int classId, long fileId, String type, boolean stripped, Map<String, Object> data) {
}
