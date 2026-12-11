package com.litebuilder.addon;

import com.litebuilder.addon.modules.LiteBuilder;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class LiteBuilderAddon extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("LiteBuilder");

    @Override
    public void onInitialize() {
        LOG.info("LiteBuilder addon loaded");
        Modules.get().add(new LiteBuilder());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.litebuilder.addon";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("you", "litebuilder-meteor");
    }
}
