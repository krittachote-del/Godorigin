package com.godorigin;

import net.minecraftforge.fml.common.Mod;

@Mod(GodOrigin.ID)
public class GodOrigin {
    public static final String ID = "godorigin";

    public GodOrigin() {
        Net.register();
    }
}
