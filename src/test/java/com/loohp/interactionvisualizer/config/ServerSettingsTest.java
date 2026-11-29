package com.loohp.interactionvisualizer.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ServerSettingsTest {
    @Test void everyEnumValueIsAvailableInSharedDefaults() {
        for (ServerSetting setting : ServerSetting.values()) {
            assertEquals(setting.value(), ServerSettings.INSTANCE.get(setting.path()), setting.path());
        }
    }

    @Test void nestedInputsAreDefensivelyCopied() {
        List<Object> list = new ArrayList<>(List.of("initial"));
        Map<String, Object> map = new HashMap<>();
        map.put("list", list);
        ServerSettings settings = new ServerSettings(map);
        list.add("changed");
        map.clear();
        assertEquals(List.of("initial"), settings.getList("list"));
        assertThrows(UnsupportedOperationException.class, () -> settings.values().clear());
        assertThrows(UnsupportedOperationException.class, () -> settings.getList("list").clear());
    }

    @Test void sectionsRemainAvailable() {
        assertTrue(ServerSettings.INSTANCE.isConfigurationSection("Messages.ModuleName"));
        assertEquals("홀로그램", ServerSettings.INSTANCE.getConfigurationSection("Messages.ModuleName").getString("hologram"));
    }
}
