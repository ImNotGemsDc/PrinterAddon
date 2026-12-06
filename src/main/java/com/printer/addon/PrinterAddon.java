package com.printer.addon;

import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Modules;

public class PrinterAddon extends MeteorAddon {
    @Override
    public void onInitialize() {
        Modules.get().add(new LitematicaPrinter());
    }

    @Override
    public String getPackage() {
        return "com.printer.addon";
    }
}
