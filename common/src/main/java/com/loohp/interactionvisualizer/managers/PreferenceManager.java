/*
 * This file is part of InteractionVisualizer.
 *
 * Copyright (C) 2025. LoohpJames <jamesloohp@gmail.com>
 * Copyright (C) 2025. Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package com.loohp.interactionvisualizer.managers;

import com.loohp.interactionvisualizer.InteractionVisualizer;
import com.loohp.interactionvisualizer.api.InteractionVisualizerAPI.Modules;
import com.loohp.interactionvisualizer.objectholders.EntryKey;
import com.loohp.interactionvisualizer.objectholders.SynchronizedFilteredCollection;
import com.loohp.platformscheduler.Scheduler;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/**
 * 플레이어별 시각효과 켜기/끄기 설정.
 * 기본값은 전부 꺼짐이고, 플레이어가 켠 항목만 PDC에 모듈별 문자열 목록(kokonut_ineteraction:enabled_&lt;모듈&gt;)으로 저장한다.
 * 파일·DB는 쓰지 않는다. 오프라인 플레이어는 읽을 수 없으므로 전부 꺼짐으로 취급한다.
 */
public class PreferenceManager implements Listener, AutoCloseable {

    private static final PersistentDataType<List<String>, List<String>> STRING_LIST = PersistentDataType.LIST.strings();

    private final InteractionVisualizer plugin;
    private final List<EntryKey> entries;
    private final Map<UUID, Map<Modules, Set<EntryKey>>> preferences;
    private final Map<Modules, NamespacedKey> keys;

    private final SynchronizedFilteredCollection<Player> backingPlayerList;

    private final AtomicBoolean valid;

    public PreferenceManager(InteractionVisualizer plugin) {
        this.plugin = plugin;
        this.valid = new AtomicBoolean(true);
        this.entries = Collections.synchronizedList(new ArrayList<>());
        this.preferences = new ConcurrentHashMap<>();
        this.keys = new EnumMap<>(Modules.class);
        for (Modules module : Modules.values()) {
            keys.put(module, new NamespacedKey(plugin, "enabled_" + module.name().toLowerCase()));
        }
        this.backingPlayerList = SynchronizedFilteredCollection.from(new LinkedHashSet<>());
        for (Player player : Bukkit.getOnlinePlayers()) {
            loadPlayer(player);
            backingPlayerList.add(player);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public synchronized void close() {
        valid.set(false);
        for (Player player : Bukkit.getOnlinePlayers()) {
            writePlayer(player);
        }
        backingPlayerList.clear();
        preferences.clear();
    }

    public boolean isValid() {
        return valid.get();
    }

    public void registerEntry(EntryKey entryKey) {
        registerEntry(Collections.singletonList(entryKey));
    }

    public void registerEntry(EntryKey... entryKeys) {
        if (entryKeys.length == 0) {
            return;
        }
        registerEntry(Arrays.asList(entryKeys));
    }

    public void registerEntry(List<EntryKey> entryKeys) {
        synchronized (entries) {
            for (EntryKey entry : entryKeys) {
                if (!entries.contains(entry)) {
                    entries.add(entry);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoinEvent(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        loadPlayer(player);
        backingPlayerList.add(player);
        InteractionVisualizer.asyncExecutorManager.runTaskAsynchronously(() -> updatePlayer(player, false));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuitEvent(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        backingPlayerList.remove(player);
        writePlayer(player);
        preferences.remove(player.getUniqueId());
    }

    /** PDC에서 읽어 메모리에 올린다. 플레이어 스레드에서 호출. */
    private void loadPlayer(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Map<Modules, Set<EntryKey>> info = new EnumMap<>(Modules.class);
        for (Modules module : Modules.values()) {
            Set<EntryKey> enabled = ConcurrentHashMap.newKeySet();
            List<String> values = pdc.get(keys.get(module), STRING_LIST);
            if (values != null) {
                for (String value : values) {
                    try {
                        enabled.add(new EntryKey(value));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            info.put(module, enabled);
        }
        preferences.put(player.getUniqueId(), info);
    }

    /** 메모리 값을 PDC에 쓴다. 플레이어 스레드에서 호출. */
    private void writePlayer(Player player) {
        Map<Modules, Set<EntryKey>> info = preferences.get(player.getUniqueId());
        if (info == null) {
            return;
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        for (Map.Entry<Modules, Set<EntryKey>> entry : info.entrySet()) {
            NamespacedKey key = keys.get(entry.getKey());
            if (entry.getValue().isEmpty()) {
                pdc.remove(key);
            } else {
                pdc.set(key, STRING_LIST, entry.getValue().stream().map(EntryKey::toString).sorted().toList());
            }
        }
    }

    /** 설정이 바뀌면 플레이어 스레드에서 PDC에 반영한다. */
    private void saveLater(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !valid.get()) {
            return;
        }
        Scheduler.runTask(plugin, () -> {
            if (player.isOnline()) {
                writePlayer(player);
            }
        }, player);
    }

    public void updatePlayer(Player player, boolean reset) {
        if (reset) {
            PacketManager.reset(player);
        } else {
            PacketManager.sendPlayerPackets(player);
        }
    }

    public boolean isRegisteredEntry(EntryKey entry) {
        return entries.contains(entry);
    }

    public List<EntryKey> getRegisteredEntries() {
        synchronized (entries) {
            return List.copyOf(entries);
        }
    }

    public boolean getPlayerPreference(UUID uuid, Modules module, EntryKey entry) {
        if (!entries.contains(entry)) {
            return false;
        }
        Map<Modules, Set<EntryKey>> info = preferences.get(uuid);
        if (info == null) {
            return false;
        }
        return info.get(module).contains(entry);
    }

    public Map<Modules, Map<EntryKey, Boolean>> getPlayerPreferences(UUID uuid) {
        Map<Modules, Map<EntryKey, Boolean>> preferences = new HashMap<>();
        for (Modules module : Modules.values()) {
            Map<EntryKey, Boolean> entryPreference = new HashMap<>();
            for (EntryKey entry : getRegisteredEntries()) {
                entryPreference.put(entry, getPlayerPreference(uuid, module, entry));
            }
            preferences.put(module, entryPreference);
        }
        return preferences;
    }

    private void set(UUID uuid, Modules module, EntryKey entry, boolean enabled) {
        if (!entries.contains(entry)) {
            return;
        }
        Map<Modules, Set<EntryKey>> info = preferences.get(uuid);
        if (info == null) {
            return;
        }
        if (enabled) {
            info.get(module).add(entry);
        } else {
            info.get(module).remove(entry);
        }
    }

    private void changed(UUID uuid, boolean update) {
        saveLater(uuid);
        if (update) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                updatePlayer(player, true);
            }
        }
    }

    public void setPlayerPreference(UUID uuid, Modules module, EntryKey entry, boolean enabled, boolean update) {
        set(uuid, module, entry, enabled);
        changed(uuid, update);
    }

    public void setPlayerAllPreference(UUID uuid, Modules module, boolean enabled, boolean update) {
        for (EntryKey entry : getRegisteredEntries()) {
            set(uuid, module, entry, enabled);
        }
        changed(uuid, update);
    }

    public void setPlayerAllPreference(UUID uuid, EntryKey entry, boolean enabled, boolean update) {
        for (Modules module : Modules.values()) {
            set(uuid, module, entry, enabled);
        }
        changed(uuid, update);
    }

    public void setPlayerAllPreference(UUID uuid, boolean enabled, boolean update) {
        for (Modules module : Modules.values()) {
            for (EntryKey entry : getRegisteredEntries()) {
                set(uuid, module, entry, enabled);
            }
        }
        changed(uuid, update);
    }

    private boolean disabled(UUID uuid, Modules module, EntryKey entry) {
        Map<Modules, Set<EntryKey>> info = preferences.get(uuid);
        return info == null || !info.get(module).contains(entry);
    }

    private long disabledCount(UUID uuid, Modules module) {
        Map<Modules, Set<EntryKey>> info = preferences.get(uuid);
        if (info == null) {
            return getRegisteredEntries().size();
        }
        Set<EntryKey> enabled = info.get(module);
        return getRegisteredEntries().stream().filter(entry -> !enabled.contains(entry)).count();
    }

    public boolean hasAnyPreferenceDisabled(UUID uuid, Modules module) {
        return disabledCount(uuid, module) > 0;
    }

    public boolean hasAnyPreferenceDisabled(UUID uuid, EntryKey entry) {
        if (!entries.contains(entry)) {
            return false;
        }
        for (Modules module : Modules.values()) {
            if (disabled(uuid, module, entry)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnyPreferenceDisabled(UUID uuid) {
        for (Modules module : Modules.values()) {
            if (hasAnyPreferenceDisabled(uuid, module)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnyPreferenceEnabled(UUID uuid, Modules module) {
        if (!preferences.containsKey(uuid)) {
            return false;
        }
        return disabledCount(uuid, module) < getRegisteredEntries().size();
    }

    public boolean hasAnyPreferenceEnabled(UUID uuid, EntryKey entry) {
        if (!entries.contains(entry) || !preferences.containsKey(uuid)) {
            return false;
        }
        for (Modules module : Modules.values()) {
            if (!disabled(uuid, module, entry)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnyPreferenceEnabled(UUID uuid) {
        for (Modules module : Modules.values()) {
            if (hasAnyPreferenceEnabled(uuid, module)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAllPreferenceEnabled(UUID uuid, Modules module) {
        return disabledCount(uuid, module) == 0;
    }

    public boolean hasAllPreferenceEnabled(UUID uuid, EntryKey entry) {
        if (!entries.contains(entry)) {
            return false;
        }
        for (Modules module : Modules.values()) {
            if (disabled(uuid, module, entry)) {
                return false;
            }
        }
        return true;
    }

    public boolean hasAllPreferenceEnabled(UUID uuid) {
        for (Modules module : Modules.values()) {
            if (!hasAllPreferenceEnabled(uuid, module)) {
                return false;
            }
        }
        return true;
    }

    public Collection<Player> getPlayerList(Modules module, EntryKey entry) {
        BooleanSupplier serverSetting;
        switch (module) {
            case HOLOGRAM:
                serverSetting = () -> InteractionVisualizer.hologramsEnabled && !InteractionVisualizer.hologramsDisabled.contains(entry);
                break;
            case ITEMDROP:
                serverSetting = () -> InteractionVisualizer.itemDropEnabled && !InteractionVisualizer.itemDropDisabled.contains(entry);
                break;
            case ITEMSTAND:
                serverSetting = () -> InteractionVisualizer.itemStandEnabled && !InteractionVisualizer.itemStandDisabled.contains(entry);
                break;
            default:
                serverSetting = () -> true;
                break;
        }
        return SynchronizedFilteredCollection.filter(backingPlayerList, player -> {
            if (!serverSetting.getAsBoolean()) {
                return false;
            }
            if (!isRegisteredEntry(entry)) {
                return false;
            }
            return getPlayerPreference(player.getUniqueId(), module, entry);
        });
    }

    public Collection<Player> getPlayerListIgnoreServerSetting(Modules module, EntryKey entry) {
        return SynchronizedFilteredCollection.filter(backingPlayerList, player -> {
            if (!isRegisteredEntry(entry)) {
                return false;
            }
            return getPlayerPreference(player.getUniqueId(), module, entry);
        });
    }

    public Collection<Player> getPlayerList() {
        return Collections.unmodifiableCollection(backingPlayerList);
    }

}
