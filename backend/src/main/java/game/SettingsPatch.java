package game;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Validates the complete patch before constructing and publishing an immutable candidate. */
final class SettingsPatch {
    static Settings read(ObjectMapper json, JsonNode patch, Settings previous) throws JsonProcessingException {
        if (!(patch instanceof ObjectNode updates)) throw new IllegalArgumentException("Settings must be an object.");
        ObjectNode candidate = json.valueToTree(previous);
        merge(candidate, updates, "");
        // Generated constructors perform the final range and coupled-field checks.
        return json.treeToValue(candidate, Settings.class);
    }

    private static void merge(ObjectNode candidate, ObjectNode updates, String prefix) {
        for (var entry : updates.properties()) {
            String name = entry.getKey(), path = prefix + name;
            JsonNode value = entry.getValue();
            SettingsSchema.Field field = SettingsSchema.FIELDS.get(path);
            if (field == null) {
                if (!(candidate.get(name) instanceof ObjectNode nested) || !(value instanceof ObjectNode patch))
                    throw new IllegalArgumentException("Unknown settings field or invalid object: " + path);
                merge(nested, patch, path + ".");
                continue;
            }
            if (!value.isNumber()) throw new IllegalArgumentException("Settings must be numbers: " + path);
            double number = value.asDouble();
            Settings.check(number, field.min(), field.max());
            if (field.integer() && number != Math.rint(number))
                throw new IllegalArgumentException("Settings must be whole numbers: " + path);
            if (field.fixed() && number != field.defaultValue())
                throw new IllegalArgumentException("These encounter settings are fixed: " + path);
            candidate.set(name, value);
        }
    }

    private SettingsPatch() {}
}
