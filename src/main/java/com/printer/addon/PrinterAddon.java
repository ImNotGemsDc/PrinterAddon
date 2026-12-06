package com.printer.addon;

import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;

public class PrinterAddon extends MeteorAddon {
    public static final Category CATEGORY = new Category("Printer");

    @Override
    public void onInitialize() {
        Modules.get().add(new LitematicaPrinter());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.printer.addon";
    }
}
