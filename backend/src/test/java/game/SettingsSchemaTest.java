package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SettingsSchemaTest {
    final ObjectMapper json = new ObjectMapper();

    ObjectNode patch(String path, double value) {
        ObjectNode node = json.createObjectNode();
        String[] parts = path.split("\\.");
        if (parts.length == 1) node.put(path, value);
        else node.putObject(parts[0]).put(parts[1], value);
        return node;
    }

    @Test void everyParameterHasMatchingDefaultsBoundsAndFixedOrIntegerEnforcement() throws Exception {
        Settings defaults = Settings.defaults();
        ObjectNode complete = json.valueToTree(defaults);
        assertEquals(defaults, SettingsPatch.read(json, complete, defaults));
        int leaves = 0;
        for (var entry : complete.properties()) leaves += entry.getValue().isObject() ? entry.getValue().size() : 1;
        assertEquals(leaves, SettingsSchema.FIELDS.size());
        for (var field : SettingsSchema.FIELDS.values()) {
            assertEquals(field.defaultValue(), complete.at("/" + field.path().replace('.', '/')).asDouble(), field.path());
            assertEquals(defaults, SettingsPatch.read(json, patch(field.path(), field.defaultValue()), defaults));
            for (double invalid : new double[] { Math.nextDown(field.min()), Math.nextUp(field.max()), Double.NaN, Double.POSITIVE_INFINITY }) {
                ObjectNode update = patch(field.path(), invalid);
                update.put(field.path().equals("playerSpeed") ? "playerRate" : "playerSpeed", 50);
                assertThrows(Exception.class, () -> SettingsPatch.read(json, update, defaults), field.path());
                assertEquals(400, defaults.playerSpeed());
            }
            if (field.fixed() || field.integer()) {
                double invalid = field.fixed() ? Math.nextUp(field.defaultValue()) : field.min() + .5;
                assertThrows(Exception.class, () -> SettingsPatch.read(json, patch(field.path(), invalid), defaults), field.path());
            }
        }
    }

    @Test void malformedPatchesNeverCoerceStringsNullBooleansArraysOrTruncateCounts() throws Exception {
        Settings previous = Settings.defaults();
        for (String invalid : List.of("null", "[]", "1", "{\"playerHp\":null}", "{\"playerHp\":\"20\"}",
                "{\"playerHp\":true}", "{\"classes\":null}", "{\"classes\":[]}", "{\"classes\":3}",
                "{\"classes\":{\"aceMaxStacks\":2.999999999}}", "{\"classes\":{\"aceMaxStacks\":\"3\"}}",
                "{\"classes\":{\"unknown\":1}}", "{\"unknown\":{}}", "{\"damage\":{\"book\":{}}}")) {
            var patch = json.readTree(invalid);
            assertThrows(Exception.class, () -> SettingsPatch.read(json, patch, previous), invalid);
        }
        assertEquals(3, SettingsPatch.read(json, json.readTree("{\"classes\":{\"aceMaxStacks\":3.0}}"), previous).classes().aceMaxStacks());
    }

    @Test void coupledConstraintsUseTheMergedCandidateAndUnchangedFieldsSurvive() throws Exception {
        Settings previous = SettingsPatch.read(json, json.readTree("""
                {"classes":{"voltMaxCharges":4,"voltDischargeCost":3},"rainStartSpeed":1000,"rainEndSpeed":1100}
                """), Settings.defaults());
        for (String invalid : List.of("{\"classes\":{\"voltMaxCharges\":2}}", "{\"rainEndSpeed\":900}",
                "{\"rainStartInterval\":0.05}", "{\"pickupUpgradeMinInterval\":20}")) {
            var patch = json.readTree(invalid);
            assertThrows(Exception.class, () -> SettingsPatch.read(json, patch, previous));
        }
        Settings next = SettingsPatch.read(json, json.readTree("{\"classes\":{\"voltDischargeCost\":2,\"voltMaxCharges\":2},\"damage\":{\"book\":3.25}}"), previous);
        assertEquals(2, next.classes().voltMaxCharges()); assertEquals(2, next.classes().voltDischargeCost());
        assertEquals(previous.classes().aceQCooldown(), next.classes().aceQCooldown());
        assertEquals(3.3, next.damage().book()); assertEquals(1000, next.rainStartSpeed());
        assertEquals(previous.scaling(), next.scaling()); assertEquals(previous.kirill(), next.kirill());
    }
}
