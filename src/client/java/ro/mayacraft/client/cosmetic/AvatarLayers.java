package ro.mayacraft.client.cosmetic;

/** Octetul brut cu straturile skinului, pus pe jucatori de mixin. */
public interface AvatarLayers {
    byte mayacraft$layers();

    /** Doar pentru teste. */
    void mayacraft$layers(byte layers);
}
