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
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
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
 * 켠 항목만 PDC에 모듈별 문자열 목록(kokonut_ineteraction:enabled_&lt;모듈&gt;)으로 저장한다.
 * 기본값: {@link #DEFAULT_ENABLED}(제작대·상자·큰 상자·모루·셜커 상자·아이템·통)과 {@link #KOKONUT_ENTRIES}는 켜짐, 나머지는 꺼짐.
 * {@link #KOKONUT_ENTRIES}는 이 플러그인이 그리지 않는 에고버스 표시(판매 상자 남은 시간 = Kokonut_UI ShippingBins,
 * 장인 설비(씨앗 변환기·치즈 생산기) 결과물·남은 시간 = Kokonut_Contents ArtisanMachine)의 켜기/끄기 칸이다. 그 플러그인들이
 * {@code InteractionVisualizerAPI.hasAnyPreferenceEnabled(uuid, entry)}로 읽어 플레이어별로 보이거나 숨긴다.
 * 기본값은 접속 시 표식(kokonut_ineteraction:{@value #DEFAULTS_MARKER})이 없는 플레이어에게 한 번만 넣고,
 * 그 뒤로는 플레이어가 끈 상태를 그대로 유지한다. 기본 목록을 바꾸면 표식 이름의 버전을 올린다.
 * 서버 사이 이동은 Kokonut_Sync가 PDC를 옮긴다. 접속 순간의 PDC는 이 서버의 옛 값이므로 동기화가 끝나면 다시 읽는다.
 * 파일·DB는 쓰지 않는다. 오프라인 플레이어는 읽을 수 없으므로 전부 꺼짐으로 취급한다.
 */
public class PreferenceManager implements Listener, AutoCloseable {

    private static final PersistentDataType<List<String>, List<String>> STRING_LIST = PersistentDataType.LIST.strings();

    /** 처음 접속(또는 기본값 도입 전 플레이어)에게 켜 주는 항목. 모든 모듈(홀로그램·아이템·드롭 아이템)에 적용. */
    public static final List<EntryKey> DEFAULT_ENABLED = List.of(
            new EntryKey("crafting_table"), new EntryKey("chest"), new EntryKey("double_chest"),
            new EntryKey("anvil"), new EntryKey("shulker_box"), new EntryKey("item"), new EntryKey("barrel"));
    private static final String DEFAULTS_MARKER = "defaults_v1";
    /** 다른 에고버스 플러그인이 그리는 표시 (판매 상자, 장인 설비). TaskManager.setup 에서 등록. */
    public static final List<EntryKey> KOKONUT_ENTRIES = List.of(new EntryKey("shipping_bin"), new EntryKey("seed_converter"));
    /** KOKONUT_ENTRIES 를 기본으로 켜 준 표식. defaults_v1 을 이미 받은 플레이어에게도 이 둘만 한 번 켠다. */
    private static final String KOKONUT_DEFAULTS_MARKER = "defaults_kokonut_v1";

    private static final String SYNC_PLUGIN = "Kokonut_Sync";
    private static final String SYNC_EVENT = "net.william278.husksync.event.BukkitSyncCompleteEvent";

    private final InteractionVisualizer plugin;
    private final List<EntryKey> entries;
    private final Map<UUID, Map<Modules, Set<EntryKey>>> preferences;
    private final Map<Modules, NamespacedKey> keys;
    private final NamespacedKey defaultsMarker;
    private final NamespacedKey kokonutDefaultsMarker;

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
        this.defaultsMarker = new NamespacedKey(plugin, DEFAULTS_MARKER);
        this.kokonutDefaultsMarker = new NamespacedKey(plugin, KOKONUT_DEFAULTS_MARKER);
        this.backingPlayerList = SynchronizedFilteredCollection.from(new LinkedHashSet<>());
        for (Player player : Bukkit.getOnlinePlayers()) {
            loadPlayer(player);
            backingPlayerList.add(player);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        // 다른 플러그인이 모두 켜진 뒤(첫 틱). 플레이어는 그 전에 들어오지 못한다.
        Scheduler.runTask(plugin, this::hookSync);
    }

    /** Kokonut_Sync가 있으면 동기화 완료 이벤트를 듣는다. paper-plugin이라 그 플러그인 클래스로더로 찾는다. */
    private void hookSync() {
        Plugin sync = Bukkit.getPluginManager().getPlugin(SYNC_PLUGIN);
        if (sync == null || !sync.isEnabled() || !valid.get()) {
            return;
        }
        try {
            Class<? extends Event> type = Class.forName(SYNC_EVENT, true, sync.getClass().getClassLoader()).asSubclass(Event.class);
            Method getUser = type.getMethod("getUser");
            Bukkit.getPluginManager().registerEvent(type, this, EventPriority.MONITOR, (listener, event) -> {
                if (!type.isInstance(event)) {
                    return;
                }
                try {
                    Object user = getUser.invoke(event);
                    Player player = Bukkit.getPlayer((UUID) user.getClass().getMethod("getUuid").invoke(user));
                    if (player != null) {
                        Scheduler.runTask(plugin, () -> reloadPlayer(player), player);
                    }
                } catch (ReflectiveOperationException | RuntimeException error) {
                    plugin.getLogger().warning("시각효과 설정: 동기화 완료 이벤트를 읽지 못했습니다: " + error);
                }
            }, plugin);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            plugin.getLogger().warning("시각효과 설정: " + SYNC_PLUGIN + " 동기화 완료를 들을 수 없어 다른 서버에서 바꾼 설정이 늦게 반영될 수 있습니다: " + error);
        }
    }

    /** 다른 서버에서 가져온 PDC로 다시 읽고, 달라졌으면 화면의 효과도 다시 보낸다. */
    private void reloadPlayer(Player player) {
        if (!valid.get() || !player.isOnline()) {
            return;
        }
        Map<Modules, Set<EntryKey>> before = preferences.get(player.getUniqueId());
        loadPlayer(player);
        if (!preferences.get(player.getUniqueId()).equals(before)) {
            updatePlayer(player, true);
        }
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
        boolean changed = false;
        if (!pdc.has(defaultsMarker)) {
            for (Set<EntryKey> enabled : info.values()) {
                enabled.addAll(DEFAULT_ENABLED);
            }
            pdc.set(defaultsMarker, PersistentDataType.BYTE, (byte) 1);
            changed = true;
        }
        if (!pdc.has(kokonutDefaultsMarker)) {
            for (Set<EntryKey> enabled : info.values()) {
                enabled.addAll(KOKONUT_ENTRIES);
            }
            pdc.set(kokonutDefaultsMarker, PersistentDataType.BYTE, (byte) 1);
            changed = true;
        }
        if (changed) {
            writePlayer(player);
        }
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
