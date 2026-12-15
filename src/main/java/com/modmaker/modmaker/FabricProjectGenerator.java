package com.modmaker.modmaker;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.lang.model.SourceVersion;

/** Creates a starter Fabric project using the current Fabric 26.3 toolchain. */
public final class FabricProjectGenerator {
    private FabricProjectGenerator() {}

    public static Path create(Path parent, String name, String modId, String packageName, String description) throws IOException {
        return create(parent, name, modId, packageName, description, List.of(), List.of());
    }

    public static Path create(Path parent, String name, String modId, String packageName, String description,
                              List<String> items, List<String> blocks) throws IOException {
        validate(name, modId, packageName, items, blocks);
        Path root = parent.resolve(modId);
        if (Files.exists(root)) throw new IOException("A folder named " + modId + " already exists there.");

        String packagePath = packageName.replace('.', '/');
        Path mainPackage = root.resolve("src/main/java").resolve(packagePath);
        Path clientPackage = root.resolve("src/client/java").resolve(packagePath);
        Path resources = root.resolve("src/main/resources");
        Files.createDirectories(mainPackage);
        Files.createDirectories(clientPackage);
        Files.createDirectories(resources);
        Files.createDirectories(root.resolve("gradle/wrapper"));

        write(root.resolve("settings.gradle"), """
                pluginManagement {
                    repositories {
                        maven { url = 'https://maven.fabricmc.net/' }
                        mavenCentral()
                        gradlePluginPortal()
                    }
                }
                rootProject.name = '%s'
                """.formatted(modId));
        write(root.resolve("gradle.properties"), """
                org.gradle.jvmargs=-Xmx1G
                org.gradle.parallel=true
                org.gradle.configuration-cache=true

                minecraft_version=26.3
                loader_version=0.20.1
                loom_version=1.19-SNAPSHOT

                version=1.0.0
                group=%s
                fabric_api_version=0.169.0+26.3
                """.formatted(packageName));
        write(root.resolve("build.gradle"), """
                plugins {
                    id 'net.fabricmc.fabric-loom' version "${loom_version}"
                    id 'maven-publish'
                }

                version = project.version
                group = project.group

                repositories { }

                loom {
                    splitEnvironmentSourceSets()
                    mods {
                        '%s' {
                            sourceSet sourceSets.main
                            sourceSet sourceSets.client
                        }
                    }
                }

                dependencies {
                    minecraft "com.mojang:minecraft:${project.minecraft_version}"
                    implementation "net.fabricmc:fabric-loader:${project.loader_version}"
                    implementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"
                }

                def modVersion = project.version.toString()
                processResources {
                    inputs.property "version", modVersion
                    filesMatching("fabric.mod.json") { expand "version": modVersion }
                }

                tasks.withType(JavaCompile).configureEach { it.options.release = 25 }

                java {
                    withSourcesJar()
                    sourceCompatibility = JavaVersion.VERSION_25
                    targetCompatibility = JavaVersion.VERSION_25
                }

                jar {
                    from("LICENSE") { rename { "${it}_%s" } }
                }
                """.formatted(modId, modId));
        write(root.resolve("gradle/wrapper/gradle-wrapper.properties"), """
                distributionBase=GRADLE_USER_HOME
                distributionPath=wrapper/dists
                distributionUrl=https\\://services.gradle.org/distributions/gradle-9.8.2-bin.zip
                networkTimeout=10000
                validateDistributionUrl=true
                zipStoreBase=GRADLE_USER_HOME
                zipStorePath=wrapper/dists
                """);
        copyResource("/fabric-template/gradlew.bat", root.resolve("gradlew.bat"));
        copyResource("/fabric-template/gradlew", root.resolve("gradlew"));
        copyResource("/fabric-template/gradle-wrapper.jar", root.resolve("gradle/wrapper/gradle-wrapper.jar"));
        write(root.resolve("LICENSE"), "CC0 1.0 Universal\n\nThis project is dedicated to the public domain.\n");

        write(resources.resolve("fabric.mod.json"), """
                {
                  "schemaVersion": 1,
                  "id": "%s",
                  "version": "${version}",
                  "name": "%s",
                  "description": "%s",
                  "authors": ["ModMaker user"],
                  "license": "CC0-1.0",
                  "environment": "*",
                  "entrypoints": {
                    "main": ["%s.MainMod"],
                    "client": ["%s.MainModClient"]
                  },
                  "depends": {
                    "fabricloader": ">=0.20.1",
                    "minecraft": "~26.3",
                    "java": ">=25",
                    "fabric-api": "*"
                  }
                }
                """.formatted(modId, json(name), json(description), packageName, packageName));
        write(mainPackage.resolve("MainMod.java"), """
                package %s;

                import net.fabricmc.api.ModInitializer;

                public class MainMod implements ModInitializer {
                    @Override
                    public void onInitialize() {
                        ModContent.initialize();
                        System.out.println("[%s] Loaded successfully!");
                    }
                }
                """.formatted(packageName, javaString(name)));
        write(clientPackage.resolve("MainModClient.java"), """
                package %s;

                import net.fabricmc.api.ClientModInitializer;

                public class MainModClient implements ClientModInitializer {
                    @Override
                    public void onInitializeClient() {
                        System.out.println("[%s] Client ready!");
                    }
                }
                """.formatted(packageName, javaString(name)));
        writeContent(mainPackage, resources, modId, packageName, items, blocks);
        return root;
    }

    public static void validate(String name, String modId, String packageName,
                                List<String> items, List<String> blocks) throws IOException {
        if (name.isBlank() || !modId.matches("[a-z][a-z0-9_-]{1,63}")
                || !SourceVersion.isName(packageName, SourceVersion.RELEASE_21)) {
            throw new IOException("Enter a mod name, a valid mod ID and a valid Java package.");
        }
        Set<String> used = new HashSet<>();
        for (String id : java.util.stream.Stream.concat(items.stream(), blocks.stream()).toList()) {
            if (!id.matches("[a-z][a-z0-9_]{0,63}") || !used.add(id)) {
                throw new IOException("Item and block IDs must be unique and use lowercase letters, numbers or underscores, starting with a letter: " + id);
            }
        }
    }

    private static void writeContent(Path mainPackage, Path resources, String modId, String packageName,
                                     List<String> items, List<String> blocks) throws IOException {
        StringBuilder registrations = new StringBuilder();
        StringBuilder names = new StringBuilder("{\n");
        Path assets = resources.resolve("assets").resolve(modId);
        for (String id : items) {
            registrations.append("        registerItem(\"").append(id).append("\");\n");
            addName(names, "item." + modId + "." + id, displayName(id));
            writeAsset(assets.resolve("models/item/" + id + ".json"),
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/diamond\"}}\n");
            writeAsset(assets.resolve("items/" + id + ".json"),
                    "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + modId + ":item/" + id + "\"}}\n");
        }
        for (String id : blocks) {
            registrations.append("        registerBlock(\"").append(id).append("\");\n");
            addName(names, "block." + modId + "." + id, displayName(id));
            writeAsset(assets.resolve("models/block/" + id + ".json"),
                    "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"minecraft:block/stone\"}}\n");
            writeAsset(assets.resolve("items/" + id + ".json"),
                    "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"" + modId + ":block/" + id + "\"}}\n");
            writeAsset(assets.resolve("blockstates/" + id + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"" + modId + ":block/" + id + "\"}}}\n");
            writeAsset(resources.resolve("data/" + modId + "/loot_table/blocks/" + id + ".json"),
                    "{\"type\":\"minecraft:block\",\"pools\":[{\"rolls\":1,\"entries\":[{\"type\":\"minecraft:item\",\"name\":\"" + modId + ":" + id + "\"}],\"conditions\":[{\"condition\":\"minecraft:survives_explosion\"}]}]}\n");
        }
        names.append("\n}\n");
        writeAsset(assets.resolve("lang/en_us.json"), names.toString());
        write(mainPackage.resolve("ModContent.java"), """
                package %s;

                import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
                import net.minecraft.core.Registry;
                import net.minecraft.core.registries.BuiltInRegistries;
                import net.minecraft.core.registries.Registries;
                import net.minecraft.resources.Identifier;
                import net.minecraft.resources.ResourceKey;
                import net.minecraft.world.item.BlockItem;
                import net.minecraft.world.item.CreativeModeTabs;
                import net.minecraft.world.item.Item;
                import net.minecraft.world.level.block.Block;
                import net.minecraft.world.level.block.state.BlockBehaviour;

                public final class ModContent {
                    private ModContent() {}
                    public static void initialize() {
                %s    }
                    private static void registerItem(String name) {
                        Identifier id = Identifier.fromNamespaceAndPath("%s", name);
                        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
                        Item item = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
                        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(tab -> tab.accept(item));
                    }
                    private static void registerBlock(String name) {
                        Identifier id = Identifier.fromNamespaceAndPath("%s", name);
                        ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
                        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
                        Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey,
                                new Block(BlockBehaviour.Properties.of().strength(1.5f, 6.0f).setId(blockKey)));
                        BlockItem item = Registry.register(BuiltInRegistries.ITEM, itemKey,
                                new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(itemKey)));
                        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(tab -> tab.accept(item));
                    }
                }
                """.formatted(packageName, registrations, modId, modId));
    }

    private static void addName(StringBuilder names, String key, String name) {
        if (names.length() > 2) names.append(",\n");
        names.append("  \"").append(json(key)).append("\": \"").append(json(name)).append("\"");
    }

    private static String displayName(String id) {
        StringBuilder result = new StringBuilder();
        for (String word : id.split("_")) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
        }
        return result.toString();
    }

    private static void writeAsset(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        write(path, content);
    }

    private static String javaString(String value) {
        StringBuilder escaped = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (c == '\\') escaped.append("\\\\");
            else if (c == '"') escaped.append("\\\"");
            else if (c < 32 || c == 127) escaped.append(String.format("\\%03o", (int) c));
            else escaped.append(c);
        }
        return escaped.toString();
    }

    private static String json(String value) {
        StringBuilder escaped = new StringBuilder();
        for (char c : value.toCharArray()) {
            switch (c) {
                case '\\' -> escaped.append("\\\\");
                case '"' -> escaped.append("\\\"");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> { if (c < 32) escaped.append(String.format("\\u%04x", (int) c)); else escaped.append(c); }
            }
        }
        return escaped.toString();
    }

    private static void write(Path path, String content) throws IOException {
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }

    private static void copyResource(String resource, Path target) throws IOException {
        try (InputStream stream = FabricProjectGenerator.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("Missing project template file: " + resource);
            Files.copy(stream, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
