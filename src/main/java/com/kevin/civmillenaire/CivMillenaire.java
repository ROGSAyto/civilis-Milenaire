package com.kevin.civmillenaire;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Compatibility add-on between Millénaire and Civilis.
 *
 * <p>Civilis ("civil") suppresses hostile-mob spawning inside "civilized" areas, where the
 * civilization level of a position is derived from nearby blocks plus registered base-score
 * sources (Town Centers, Farm Shrines, and anything contributed through its public
 * {@code civil.civilization.BaseScoreApi}). Millénaire builds full villages but Civilis has no
 * knowledge of them, so its mob-suppression and minimap zones never cover them.
 *
 * <p>This mod bridges the gap: every server-side tick (throttled) it enumerates Millénaire's
 * villages and registers each one's bounds with Civilis as a base-score source, so villages count
 * as civilized areas. See {@link VillageCivilizationBridge} for the actual logic.
 */
@Mod(CivMillenaire.MODID)
public final class CivMillenaire {

    public static final String MODID = "civmillenaire";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CivMillenaire(IEventBus modEventBus, ModContainer modContainer) {
        // Register our config so FML creates/loads it for us.
        modContainer.registerConfig(ModConfig.Type.COMMON, CivMillenaireConfig.SPEC);

        // The bridge listens to game (not mod-lifecycle) events on the NeoForge bus.
        NeoForge.EVENT_BUS.register(VillageCivilizationBridge.class);

        LOGGER.info("[civmillenaire] Loaded: Millénaire villages will be registered as Civilis civilized areas.");
    }
}
