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
import com.loohp.yamlconfiguration.YamlConfiguration;
import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.io.IOException;
import java.io.InputStream;
import java.util.EnumSet;
import java.util.Set;

public class MaterialManager {

    private static YamlConfiguration config;

    private static Set<Material> tools = EnumSet.noneOf(Material.class);
    private static Set<Material> standing = EnumSet.noneOf(Material.class);
    private static Set<Material> lowblocks = EnumSet.noneOf(Material.class);
    private static Set<Material> blockexceptions = EnumSet.noneOf(Material.class);
    private static Set<Material> nonSolid = EnumSet.noneOf(Material.class);

    /** 플러그인 JAR 안의 material.yml을 읽는다. 데이터 폴더에는 쓰지 않는다. */
    public static void setup() {
        try (InputStream stream = InteractionVisualizer.plugin.getResource("material.yml")) {
            config = new YamlConfiguration(stream);
        } catch (IOException e) {
            throw new IllegalStateException("material.yml을 읽을 수 없습니다.", e);
        }
        reload();
    }

    public static YamlConfiguration getMaterialConfig() {
        return config;
    }

    public static void reload() {
        getTools().clear();
        getBlockexceptions().clear();
        getStanding().clear();
        getLowblocks().clear();
        getNonSolid().clear();

        for (String material : MaterialManager.getMaterialConfig().getStringList("Tools")) {
            try {
                getTools().add(Material.valueOf(material));
            } catch (Exception e) {
            }
        }

        for (String material : MaterialManager.getMaterialConfig().getStringList("BlockExceptions")) {
            try {
                getBlockexceptions().add(Material.valueOf(material));
            } catch (Exception e) {
            }
        }

        for (String material : MaterialManager.getMaterialConfig().getStringList("Standing")) {
            try {
                getStanding().add(Material.valueOf(material));
            } catch (Exception e) {
            }
        }

        for (String material : MaterialManager.getMaterialConfig().getStringList("LowBlocks")) {
            try {
                getLowblocks().add(Material.valueOf(material));
            } catch (Exception e) {
            }
        }

        for (Material material : Material.values()) {
            if (!material.isBlock()) {
                continue;
            }
            if (!material.isSolid()) {
                getNonSolid().add(material);
            }
        }
    }

    public static Set<Material> getTools() {
        return tools;
    }

    public static void setTools(EnumSet<Material> tools) {
        MaterialManager.tools = tools;
    }

    public static Set<Material> getStanding() {
        return standing;
    }

    public static void setStanding(Set<Material> standing) {
        if (standing instanceof EnumSet<?>) {
            MaterialManager.standing = EnumSet.copyOf(standing);
        } else {
            MaterialManager.standing = EnumSet.noneOf(Material.class);
            MaterialManager.standing.addAll(standing);
        }
    }

    public static Set<Material> getLowblocks() {
        return lowblocks;
    }

    public static void setLowblocks(Set<Material> lowblocks) {
        if (lowblocks instanceof EnumSet<?>) {
            MaterialManager.lowblocks = EnumSet.copyOf(lowblocks);
        } else {
            MaterialManager.lowblocks = EnumSet.noneOf(Material.class);
            MaterialManager.lowblocks.addAll(lowblocks);
        }
    }

    public static Set<Material> getBlockexceptions() {
        return blockexceptions;
    }

    public static void setBlockexceptions(Set<Material> blockexceptions) {
        if (blockexceptions instanceof EnumSet<?>) {
            MaterialManager.blockexceptions = EnumSet.copyOf(blockexceptions);
        } else {
            MaterialManager.blockexceptions = EnumSet.noneOf(Material.class);
            MaterialManager.blockexceptions.addAll(blockexceptions);
        }
    }

    public static Set<Material> getNonSolid() {
        return nonSolid;
    }

    public static void setNonSolid(Set<Material> nonSolid) {
        if (nonSolid instanceof EnumSet<?>) {
            MaterialManager.nonSolid = EnumSet.copyOf(nonSolid);
        } else {
            MaterialManager.nonSolid = EnumSet.noneOf(Material.class);
            MaterialManager.nonSolid.addAll(nonSolid);
        }
    }

}
