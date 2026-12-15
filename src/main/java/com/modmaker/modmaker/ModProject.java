package com.modmaker.modmaker;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** An editable ModMaker project. Existing IDs never change when names are edited. */
public final class ModProject {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String METADATA = ".modmaker/project.json";
    private static final Pattern REGISTRATION = Pattern.compile("(?m)^\\s*register(Item|Block)\\(\"([a-z][a-z0-9_]{0,63})\"\\);\\s*$");
    private final Path root;
    private State state;
    private List<Entry> savedEntries;
    private String metadataHash;
    private final Map<String, byte[]> pendingTextures = new HashMap<>();
    private final Map<String, byte[]> pendingSounds = new HashMap<>();
    private String savedSettings;
    public record CreativeTab(String icon, List<String> contents) {}
    public record GuiConfig(String body, String closeLabel) {}
    public record BlockAttributes(float hardness, float resistance, float friction, float speed, float breakSpeed, boolean sticky) {}
    private static final BlockAttributes DEFAULT_BLOCK = new BlockAttributes(1.5f, 6f, 0.6f, 1f, 1f, false);
    public record Interaction(String slot, String trigger, String action, String target, int quantity, String key) {}
    public static final List<String> VANILLA_TABS = List.of("building_blocks", "colored_blocks", "natural_blocks", "functional_blocks", "redstone_blocks", "tools_and_utilities", "combat", "food_and_drinks", "ingredients", "spawn_eggs", "op_blocks");
    private static final Set<String> BLOCK_EVENTS = Set.of("break", "step", "place", "hit", "fall");
    private static final long MAX_PNG_BYTES = 8L * 1024 * 1024;

    public record Entry(String type, String id, String name) {
        public boolean isContent() { return type.equals("item") || type.equals("block"); }
        @Override public String toString() { return (type.equals("item") ? "Item" : type.equals("block") ? "Block" : type.equals("gui") ? "GUI" : "Creative tab") + "  •  " + name + "   (" + id + ")"; }
    }
    private static final class State {
        int format = 1;
        String name;
        String modId;
        String packageName;
        String description;
        List<Entry> entries = new ArrayList<>();
        Map<String, String> baselines = new HashMap<>();
        Map<String, String> textureHashes = new HashMap<>();
        Map<String, Map<String, String>> sounds = new HashMap<>();
        Map<String, String> soundHashes = new HashMap<>();
        Map<String, CreativeTab> tabs = new HashMap<>();
        Map<String, List<String>> vanillaTabs = new HashMap<>();
        Map<String, List<Interaction>> interactions = new HashMap<>();
        Map<String, BlockAttributes> blockAttributes = new HashMap<>();
        Map<String, GuiConfig> guis = new HashMap<>();
    }
    private ModProject(Path root, State state, String metadataHash) {
        this.root = root;
        this.state = state;
        this.savedEntries = List.copyOf(state.entries);
        this.metadataHash = metadataHash;
        this.savedSettings = settingsSnapshot();
    }
    public Path root() { return root; }
    public String name() { return state.name; }
    public String modId() { return state.modId; }
    public List<Entry> entries() { return List.copyOf(state.entries); }
    public boolean isDirty() { return metadataHash == null || !state.entries.equals(savedEntries) || !pendingTextures.isEmpty() || !pendingSounds.isEmpty() || !settingsSnapshot().equals(savedSettings); }
    private String settingsSnapshot() { return JSON.toJson(state.sounds) + JSON.toJson(state.tabs) + JSON.toJson(state.vanillaTabs) + JSON.toJson(state.interactions) + JSON.toJson(state.blockAttributes) + JSON.toJson(state.guis); }
    public GuiConfig gui(Entry entry) { return state.guis.getOrDefault(entry.id(), new GuiConfig("", "Close")); }
    public void validateGui(Entry entry, GuiConfig config) throws IOException {
        if (!state.entries.contains(entry) || !entry.type().equals("gui") || config == null || config.body() == null || config.closeLabel() == null || config.body().length() > 1000 || config.closeLabel().isBlank() || config.closeLabel().length() > 40 || config.closeLabel().chars().anyMatch(Character::isISOControl) || config.body().chars().anyMatch(c -> Character.isISOControl(c) && c != '\n')) throw new IOException("GUI text must be at most 1000 characters, with a close button label of 1–40 characters.");
    }
    public void setGui(Entry entry, GuiConfig config) throws IOException { validateGui(entry, config); state.guis.put(entry.id(), config); }
    public BlockAttributes blockAttributes(Entry entry) { return state.blockAttributes.getOrDefault(entry.id(), DEFAULT_BLOCK); }
    public void validateBlockAttributes(Entry entry, BlockAttributes a) throws IOException {
        if (!state.entries.contains(entry) || !entry.type().equals("block") || a == null || !Float.isFinite(a.hardness()) || a.hardness() < 0 || a.hardness() > 10000 || !Float.isFinite(a.resistance()) || a.resistance() < 0 || a.resistance() > 1000000 || !Float.isFinite(a.friction()) || a.friction() < 0 || a.friction() > 1 || !Float.isFinite(a.speed()) || a.speed() < 0 || a.speed() > 5 || !Float.isFinite(a.breakSpeed()) || a.breakSpeed() < 0.01f || a.breakSpeed() > 100) throw new IOException("Attributes out of range: hardness 0–10000, resistance 0–1000000, slipperiness 0–1, movement speed 0–5, break speed 0.01–100.");
    }
    public void setBlockAttributes(Entry entry, BlockAttributes a) throws IOException { validateBlockAttributes(entry, a); state.blockAttributes.put(entry.id(), a); }
    String editorSnapshot() { return JSON.toJson(state.entries) + settingsSnapshot(); }
    public Map<String, String> sounds(Entry e) { return Map.copyOf(state.sounds.getOrDefault(e.id(), Map.of())); }
    public CreativeTab creativeTab(Entry e) { return state.tabs.getOrDefault(e.id(), new CreativeTab("", List.of())); }
    public List<Interaction> interactions(Entry e) { return List.copyOf(state.interactions.getOrDefault(e.id(), List.of())); }
    public List<String> vanillaTabs(Entry e) { return List.copyOf(state.vanillaTabs.getOrDefault(e.id(), List.of(e.type().equals("block") ? "building_blocks" : "ingredients"))); }
    public void setMembership(Entry entry, List<String> vanilla, List<String> custom) throws IOException {
        if (!state.entries.contains(entry) || !entry.isContent() || !VANILLA_TABS.containsAll(vanilla) || new HashSet<>(vanilla).size() != vanilla.size()) throw new IOException("Invalid creative tab selection.");
        Set<String> ids = new HashSet<>(); for (Entry t : state.entries) if (t.type().equals("tab")) ids.add(t.id());
        if (!ids.containsAll(custom) || new HashSet<>(custom).size() != custom.size()) throw new IOException("Invalid custom creative tab selection.");
        state.vanillaTabs.put(entry.id(), List.copyOf(vanilla));
        for (String id : ids) {
            CreativeTab tab = state.tabs.getOrDefault(id, new CreativeTab("", List.of()));
            List<String> items = new ArrayList<>(tab.contents()); items.remove(entry.id()); if (custom.contains(id)) items.add(entry.id());
            state.tabs.put(id, new CreativeTab(tab.icon(), items));
        }
    }
    public void validateInteractions(Entry entry, List<Interaction> rules) throws IOException {
        if (!state.entries.contains(entry) || !entry.isContent() || rules.size() > 32) throw new IOException("Select an item or block; up to 32 rules are allowed.");
        Set<String> slots = new HashSet<>();
        for (Interaction r : rules) {
            if (r == null || r.slot() == null || !r.slot().matches("i[0-9a-f]{12}") || !slots.add(r.slot()) || !Set.of("click", "shift_click", "key", "placed", "attack_block").contains(r.trigger()) || (r.trigger().equals("placed") && !entry.type().equals("block")) || !Set.of("sound", "place", "remove", "give", "message", "effect", "break_block", "heal", "experience", "open_gui").contains(r.action()) || r.key() == null || !r.key().matches("[A-Z]") || r.target() == null || r.quantity() < 1 || r.quantity() > 64) throw new IOException("Invalid interaction rule.");
            if (r.action().equals("sound")) { if (!r.target().equals("custom") && !r.target().matches("minecraft:[a-z0-9_./]+")) throw new IOException("Choose a sound."); }
            else if (r.action().equals("message")) {
                if (r.target().isBlank() || r.target().length() > 160 || r.target().chars().anyMatch(Character::isISOControl)) throw new IOException("Enter a message of up to 160 characters.");
            } else if (r.action().equals("effect")) {
                if (!r.target().matches("minecraft:[a-z0-9_./]+")) throw new IOException("Choose a Minecraft effect ID.");
            } else if (r.action().equals("open_gui")) {
                if (state.entries.stream().noneMatch(e -> e.type().equals("gui") && e.id().equals(r.target()))) throw new IOException("Choose a GUI from this project.");
            } else if (r.action().equals("heal") || r.action().equals("experience")) {
                if (!r.target().equals("self")) throw new IOException("Choose the player.");
            } else if (r.action().equals("break_block")) {
                if (!r.target().equals("clicked_block")) throw new IOException("Choose the clicked block.");
            } else {
                if (!r.target().matches("[a-z][a-z0-9_-]{1,63}:[a-z0-9_./-]+")) throw new IOException("Choose a valid item or block.");
                if (r.target().startsWith(state.modId + ":")) {
                    String id = r.target().substring(state.modId.length()+1);
                    if (state.entries.stream().noneMatch(e -> e.id().equals(id) && (!r.action().equals("place") ? e.isContent() : e.type().equals("block")))) throw new IOException("The selected mod item or block no longer exists.");
                } else if (!r.target().startsWith("minecraft:")) throw new IOException("Choose a Minecraft or mod item or block.");
            }
        }
    }
    public void setInteractions(Entry entry, List<Interaction> rules) throws IOException { validateInteractions(entry, rules); state.interactions.put(entry.id(), List.copyOf(rules)); }

    public void setSounds(Entry entry, Map<String, String> choices, Map<String, byte[]> imports) throws IOException {
        if (!state.entries.contains(entry) || !entry.isContent()) throw new IOException("Select an item or block.");
        Set<String> allowed = entry.type().equals("item") ? Set.of("use") : BLOCK_EVENTS;
        for (var c : choices.entrySet()) {
            if (!(allowed.contains(c.getKey()) || c.getKey().matches("i[0-9a-f]{12}")) || !(c.getValue().equals("custom") || c.getValue().matches("minecraft:[a-z0-9_./]+")))
                throw new IOException("Invalid sound selection.");
            String key = entry.id() + "_" + c.getKey();
            if (c.getValue().equals("custom") && !imports.containsKey(c.getKey()) && !state.soundHashes.containsKey(key) && !pendingSounds.containsKey(key))
                throw new IOException("Choose an audio file for " + c.getKey() + ".");
        }
        for (var sound : imports.entrySet()) {
            if (!(allowed.contains(sound.getKey()) || sound.getKey().matches("i[0-9a-f]{12}")) || !"custom".equals(choices.get(sound.getKey())) || sound.getValue().length == 0 || sound.getValue().length > 32 * 1024 * 1024)
                throw new IOException("Invalid audio file.");
        }
        state.sounds.put(entry.id(), new HashMap<>(choices));
        imports.forEach((event, bytes) -> pendingSounds.put(entry.id() + "_" + event, bytes.clone()));
    }
    public void setCreativeTab(Entry entry, String icon, List<String> contents) throws IOException {
        if (!state.entries.contains(entry) || !entry.type().equals("tab")) throw new IOException("Select a creative tab.");
        Set<String> ids = new HashSet<>();
        for (Entry e : state.entries) if (e.isContent()) ids.add(e.id());
        if ((!icon.isEmpty() && !ids.contains(icon)) || !ids.containsAll(contents) || new HashSet<>(contents).size() != contents.size())
            throw new IOException("The tab icon or contents are invalid.");
        state.tabs.put(entry.id(), new CreativeTab(icon, List.copyOf(contents)));
    }

    /** Stage a PNG in memory; the source file is never moved or modified. */
    public void setTexture(Entry entry, Path png) throws IOException {
        if (!state.entries.contains(entry) || !entry.isContent()) throw new IOException("Select an item or block in this project.");
        if (!Files.isRegularFile(png) || Files.size(png) > MAX_PNG_BYTES)
            throw new IOException("Choose a PNG file no larger than 8 MB.");
        setTexture(entry, Files.readAllBytes(png));
    }

    /** Stage image bytes from the pixel editor, preserving the normal save conflict checks. */
    public void setTexture(Entry entry, byte[] bytes) throws IOException {
        if (!state.entries.contains(entry) || !entry.isContent()) throw new IOException("Select an item or block in this project.");
        validatePng(bytes);
        pendingTextures.put(entry.id(), bytes.clone());
    }

    /** Save a canvas without losing earlier staged work if conflict checking fails. */
    public void saveTexture(Entry entry, byte[] bytes) throws IOException {
        byte[] previous = pendingTextures.get(entry.id());
        setTexture(entry, bytes);
        try { save(); }
        catch (IOException ex) {
            if (previous == null) pendingTextures.remove(entry.id());
            else pendingTextures.put(entry.id(), previous);
            throw ex;
        }
    }

    /** Returns pending or saved image data, or null for the default texture. */
    public byte[] textureBytes(Entry entry) throws IOException {
        if (!state.entries.contains(entry) || !entry.isContent()) throw new IOException("Select an item or block in this project.");
        byte[] pending = pendingTextures.get(entry.id());
        if (pending != null) return pending.clone();
        if (!state.textureHashes.containsKey(entry.id())) return null;
        Path path = root.resolve(texturePath(state, entry));
        if (!Files.isRegularFile(path) || Files.size(path) > MAX_PNG_BYTES)
            throw new IOException("The saved PNG is missing or too large: " + path);
        byte[] bytes = Files.readAllBytes(path);
        validatePng(bytes);
        return bytes;
    }

    static void validatePng(byte[] bytes) throws IOException {
        byte[] signature = {(byte)137, 80, 78, 71, 13, 10, 26, 10};
        if (bytes.length > MAX_PNG_BYTES || bytes.length < signature.length
                || !java.util.Arrays.equals(signature, java.util.Arrays.copyOf(bytes, signature.length)))
            throw new IOException("Choose a valid PNG image no larger than 8 MB.");
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) throw new IOException("Could not read the PNG image.");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Could not read the PNG image.");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width != height || width < 1 || width > 1024)
                    throw new IOException("Use a square PNG up to 1024 × 1024 pixels (for example, 16 × 16 or 32 × 32).");
                if (reader.read(0) == null) throw new IOException("Could not read the PNG image.");
            } finally { reader.dispose(); }
        } catch (RuntimeException ex) { throw new IOException("Could not read the PNG image.", ex); }
    }

    public static String idFromName(String name) throws IOException {
        if (name == null || name.isBlank()) throw new IOException("Enter a name.");
        String id = Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (id.isEmpty()) throw new IOException("The name needs at least one Latin letter or number to make an ID.");
        if (!Character.isLetter(id.charAt(0)) || id.matches("con|prn|aux|nul|com[1-9]|lpt[1-9]")) id = "content_" + id;
        if (id.length() > 64) throw new IOException("This name makes an ID longer than 64 characters. Please shorten it.");
        return id;
    }

    public static ModProject create(Path parent, String name, String description) throws IOException {
        String id = idFromName(name);
        if (id.length() == 1) id += "_mod";
        String pkg = "com.modmaker.generated.m_" + id;
        Path root = FabricProjectGenerator.create(parent, name.trim(), id, pkg, description.trim());
        ModProject project = open(root);
        project.save();
        return project;
    }

    public static ModProject open(Path folder) throws IOException {
        Path root = folder.toAbsolutePath().normalize();
        Path meta = root.resolve(METADATA);
        try {
            JsonObject fabric = JsonParser.parseString(Files.readString(root.resolve("src/main/resources/fabric.mod.json"))).getAsJsonObject();
            if (Files.exists(meta)) {
                byte[] bytes = Files.readAllBytes(meta);
                State state = JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), State.class);
                validateState(state, fabric);
                return new ModProject(root, state, hash(bytes));
            }
            return importLegacy(root, fabric);
        } catch (IOException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new IOException("This folder is not a supported Mod Maker project, or its project data is damaged.", ex);
        }
    }

    private static ModProject importLegacy(Path root, JsonObject fabric) throws IOException {
        State s = new State();
        s.name = fabric.get("name").getAsString();
        s.modId = fabric.get("id").getAsString();
        s.description = fabric.has("description") ? fabric.get("description").getAsString() : "";
        String main = fabric.getAsJsonObject("entrypoints").getAsJsonArray("main").get(0).getAsString();
        if (!main.endsWith(".MainMod")) throw new IOException("This is not a supported Mod Maker starter project.");
        s.packageName = main.substring(0, main.length() - ".MainMod".length());
        FabricProjectGenerator.validate(s.name, s.modId, s.packageName, List.of(), List.of());
        Path mainFile = root.resolve("src/main/java").resolve(s.packageName.replace('.', '/')).resolve("MainMod.java");
        if (!Files.readString(mainFile).contains("ModContent.initialize();"))
            throw new IOException("This project has a custom initializer; Mod Maker cannot safely edit it.");
        Path content = root.resolve(contentPath(s));
        String source = Files.readString(content);
        Matcher matcher = REGISTRATION.matcher(source);
        JsonObject lang = readLang(root, s.modId);
        while (matcher.find()) {
            String type = matcher.group(1).toLowerCase(Locale.ROOT), id = matcher.group(2);
            String key = type + "." + s.modId + "." + id;
            if (!lang.has(key)) throw new IOException("The older project's translation for " + id + " is missing. No files were changed.");
            String display = lang.get(key).getAsString();
            s.entries.add(new Entry(type, id, display));
        }
        validateEntries(s.entries);
        Map<String, byte[]> generated = render(s);
        byte[] expected = generated.get(contentPath(s));
        if (expected == null || !MessageDigest.isEqual(expected, Files.readAllBytes(content)))
            throw new IOException("This older project has custom registration code. Mod Maker will not overwrite it.");
        for (var entry : generated.entrySet()) {
            if (!entry.getKey().equals(langPath(s))) s.baselines.put(entry.getKey(), hash(entry.getValue()));
        }
        return new ModProject(root, s, null);
    }

    public void validateName(String type, Entry old, String name) throws IOException {
        String id = old == null ? idFromName(name) : old.id();
        idFromName(name);
        List<Entry> candidate = new ArrayList<>(state.entries);
        if (old != null && !candidate.remove(old)) throw new IOException("The selected entry no longer exists.");
        candidate.add(new Entry(type, id, name.trim()));
        validateEntries(candidate);
    }
    public Entry add(String type, String name) throws IOException {
        String id = idFromName(name);
        if (savedEntries.stream().anyMatch(e -> e.id().equals(id)) && state.entries.stream().noneMatch(e -> e.id().equals(id)))
            throw new IOException("Save the deletion before reusing this ID.");
        Entry entry = new Entry(type, id, name.trim());
        List<Entry> candidate = new ArrayList<>(state.entries);
        candidate.add(entry);
        validateEntries(candidate);
        state.entries = candidate;
        return entry;
    }
    public Entry rename(Entry old, String name) throws IOException {
        int index = state.entries.indexOf(old);
        if (index < 0) throw new IOException("The selected entry no longer exists.");
        idFromName(name); // validate even though an existing registry ID stays unchanged
        Entry updated = new Entry(old.type(), old.id(), name.trim());
        List<Entry> candidate = new ArrayList<>(state.entries);
        candidate.set(index, updated);
        validateEntries(candidate);
        state.entries = candidate;
        return updated;
    }
    /** Describe the managed references that will be removed with an entry. */
    public List<String> deletionEffects(Entry entry) throws IOException {
        if (!state.entries.contains(entry)) throw new IOException("The selected entry no longer exists.");
        List<String> effects = new ArrayList<>();
        for (Entry e : state.entries) {
            if (e.type().equals("tab") && !e.id().equals(entry.id())) {
                CreativeTab tab = creativeTab(e);
                if (tab.icon().equals(entry.id())) effects.add("Reset icon in creative tab: " + e.name());
                if (tab.contents().contains(entry.id())) effects.add("Remove from creative tab: " + e.name());
            }
            if (!e.id().equals(entry.id())) {
                long count = interactions(e).stream().filter(r -> ((r.action().equals("place") || r.action().equals("remove") || r.action().equals("give")) && r.target().equals(state.modId + ":" + entry.id())) || (r.action().equals("open_gui") && entry.type().equals("gui") && r.target().equals(entry.id()))).count();
                if (count > 0) effects.add("Remove " + count + " interaction rule(s) from: " + e.name());
            }
        }
        return effects;
    }
    /** Remove references and registration only; orphaned files are kept rather than deleted. */
    public void deleteEntry(Entry entry) throws IOException {
        deletionEffects(entry);
        state.entries = new ArrayList<>(state.entries); state.entries.remove(entry);
        state.textureHashes.remove(entry.id()); pendingTextures.remove(entry.id());
        state.vanillaTabs.remove(entry.id()); state.tabs.remove(entry.id()); state.interactions.remove(entry.id()); state.blockAttributes.remove(entry.id()); state.guis.remove(entry.id());
        state.sounds.remove(entry.id());
        java.util.function.Predicate<String> ownerAudio = key -> key.startsWith(entry.id() + "_") && key.substring(entry.id().length()+1).matches("use|break|step|place|hit|fall|i[0-9a-f]{12}");
        state.soundHashes.keySet().removeIf(ownerAudio); pendingSounds.keySet().removeIf(ownerAudio);
        for (var t : new ArrayList<>(state.tabs.entrySet())) {
            CreativeTab value = t.getValue();
            List<String> contents = new ArrayList<>(value.contents()); contents.remove(entry.id());
            state.tabs.put(t.getKey(), new CreativeTab(value.icon().equals(entry.id()) ? "" : value.icon(), List.copyOf(contents)));
        }
        for (var item : new ArrayList<>(state.interactions.entrySet())) {
            List<Interaction> kept = item.getValue().stream().filter(r -> !(((r.action().equals("place") || r.action().equals("remove") || r.action().equals("give")) && r.target().equals(state.modId + ":" + entry.id())) || (r.action().equals("open_gui") && entry.type().equals("gui") && r.target().equals(entry.id())))).toList();
            state.interactions.put(item.getKey(), kept);
        }
    }
    private static void validateEntries(List<Entry> entries) throws IOException {
        Set<String> ids = new HashSet<>(), names = new HashSet<>();
        for (Entry e : entries) {
            if (e == null || !("item".equals(e.type()) || "block".equals(e.type()) || "tab".equals(e.type()) || "gui".equals(e.type())) || e.id() == null
                    || !e.id().matches("[a-z][a-z0-9_]{0,63}")) throw new IOException("Invalid item or block data.");
            String normalized = idFromName(e.name());
            if (!ids.add(e.id()) || !names.add(normalized)) throw new IOException("That name or ID is already used by another item or block.");
        }
        for (Entry e : entries) {
            for (Entry other : entries) {
                if (e != other && idFromName(e.name()).equals(other.id()))
                    throw new IOException("That name would use an ID already belonging to another item or block.");
            }
        }
    }
    private static void validateState(State s, JsonObject fabric) throws IOException {
        if (s != null && s.textureHashes == null) s.textureHashes = new HashMap<>();
        if (s != null && s.sounds == null) s.sounds = new HashMap<>();
        if (s != null && s.soundHashes == null) s.soundHashes = new HashMap<>();
        if (s != null && s.tabs == null) s.tabs = new HashMap<>();
        if (s != null && s.vanillaTabs == null) s.vanillaTabs = new HashMap<>();
        if (s != null && s.interactions == null) s.interactions = new HashMap<>();
        if (s != null && s.blockAttributes == null) s.blockAttributes = new HashMap<>();
        if (s != null && s.guis == null) s.guis = new HashMap<>();
        if (s == null || s.format != 1 || s.entries == null || s.baselines == null || s.name == null
                || s.modId == null || s.packageName == null || s.description == null)
            throw new IOException("Unsupported or incomplete Mod Maker project data.");
        FabricProjectGenerator.validate(s.name, s.modId, s.packageName, List.of(), List.of());
        if (!s.modId.equals(fabric.get("id").getAsString())) throw new IOException("Project metadata does not match fabric.mod.json.");
        validateEntries(s.entries);
        Set<String> ids = new HashSet<>();
        for (Entry entry : s.entries) ids.add(entry.id());
        for (var sound : s.sounds.entrySet()) {
            Entry entry = s.entries.stream().filter(e -> e.id().equals(sound.getKey())).findFirst().orElseThrow(() -> new IOException("Invalid sound entry."));
            if (!entry.isContent() || sound.getValue() == null) throw new IOException("Invalid sound settings.");
            Set<String> allowed = entry.type().equals("item") ? Set.of("use") : BLOCK_EVENTS;
            for (var choice : sound.getValue().entrySet()) if (!(allowed.contains(choice.getKey()) || choice.getKey().matches("i[0-9a-f]{12}")) || choice.getValue() == null || !(choice.getValue().equals("custom") || choice.getValue().matches("minecraft:[a-z0-9_./]+"))) throw new IOException("Invalid sound setting.");
        }
        for (var sound : s.soundHashes.entrySet()) if (!sound.getKey().matches("[a-z][a-z0-9_]{0,63}_(use|break|step|place|hit|fall|i[0-9a-f]{12})") || sound.getValue() == null || !sound.getValue().matches("[0-9a-f]{64}")) throw new IOException("Invalid audio data.");
        Set<String> contentIds = new HashSet<>();
        for (Entry e : s.entries) if (e.isContent()) contentIds.add(e.id());
        for (var tab : s.tabs.entrySet()) {
            if (s.entries.stream().noneMatch(e -> e.id().equals(tab.getKey()) && e.type().equals("tab")) || tab.getValue() == null || tab.getValue().icon() == null || tab.getValue().contents() == null || (!tab.getValue().icon().isEmpty() && !contentIds.contains(tab.getValue().icon())) || !contentIds.containsAll(tab.getValue().contents())) throw new IOException("Invalid creative tab settings.");
        }
        for (var membership : s.vanillaTabs.entrySet()) {
            if (s.entries.stream().noneMatch(e -> e.id().equals(membership.getKey()) && e.isContent()) || membership.getValue() == null || !VANILLA_TABS.containsAll(membership.getValue()) || new HashSet<>(membership.getValue()).size() != membership.getValue().size()) throw new IOException("Invalid creative tab membership.");
        }
        ModProject validator = new ModProject(Path.of("."), s, null);
        for (var setting : new HashMap<>(s.guis).entrySet()) {
            Entry owner = s.entries.stream().filter(e -> e.id().equals(setting.getKey())).findFirst().orElseThrow(() -> new IOException("Invalid GUI owner."));
            validator.validateGui(owner, setting.getValue());
        }
        for (var setting : new HashMap<>(s.blockAttributes).entrySet()) {
            Entry owner = s.entries.stream().filter(e -> e.id().equals(setting.getKey())).findFirst().orElseThrow(() -> new IOException("Invalid block attributes owner."));
            validator.setBlockAttributes(owner, setting.getValue());
        }
        for (var rules : s.interactions.entrySet()) {
            Entry owner = s.entries.stream().filter(e -> e.id().equals(rules.getKey())).findFirst().orElseThrow(() -> new IOException("Invalid interaction owner."));
            if (rules.getValue() == null) throw new IOException("Invalid interaction rules.");
            validator.validateInteractions(owner, rules.getValue());
            for (Interaction rule : rules.getValue()) if (rule.action().equals("sound") && rule.target().equals("custom") && !"custom".equals(s.sounds.getOrDefault(owner.id(), Map.of()).get(rule.slot()))) throw new IOException("Imported interaction audio is missing from project settings.");
        }
        for (var texture : s.textureHashes.entrySet()) {
            if (!ids.contains(texture.getKey()) || texture.getValue() == null || !texture.getValue().matches("[0-9a-f]{64}"))
                throw new IOException("Invalid saved texture data; no files were changed.");
        }
    }

    /** Preflight every destination before touching files; roll back our writes if a save fails. */
    public void save() throws IOException {
        validateEntries(state.entries);
        verifyInitializer();
        Path meta = root.resolve(METADATA);
        if (metadataHash == null ? Files.exists(meta) : (!Files.isRegularFile(meta) || !hash(Files.readAllBytes(meta)).equals(metadataHash)))
            throw new IOException("Project data changed outside Mod Maker. Reopen the project before saving.");
        Set<String> textured = new HashSet<>(state.textureHashes.keySet());
        textured.addAll(pendingTextures.keySet());
        Map<String, byte[]> generated = render(state, textured);
        Map<Path, byte[]> writes = new LinkedHashMap<>();
        for (var entry : generated.entrySet()) {
            String path = entry.getKey();
            if (path.equals(langPath(state))) continue;
            Path destination = root.resolve(path);
            String oldHash = state.baselines.get(path), newHash = hash(entry.getValue());
            if (oldHash == null) {
                if (Files.exists(destination)) {
                    String client = "src/client/java/" + state.packageName.replace('.', '/') + "/MainModClient.java";
                    String plain = new String(entry.getValue(), StandardCharsets.UTF_8).replace("        InteractionKeys.initialize();\n", "");
                    if (!path.equals(client) || !Files.isRegularFile(destination) || !MessageDigest.isEqual(Files.readAllBytes(destination), plain.getBytes(StandardCharsets.UTF_8))) throw new IOException("Cannot add content: this file already exists and was not created by the editor:\n" + destination);
                }
                writes.put(destination, entry.getValue());
            } else {
                if (!Files.isRegularFile(destination)) throw new IOException("A project file is missing: " + destination);
                boolean replacingTextureModel = state.entries.stream().anyMatch(e -> pendingTextures.containsKey(e.id()) && modelPath(state, e).equals(path));
                if (replacingTextureModel && !hash(Files.readAllBytes(destination)).equals(oldHash))
                    throw new IOException("This model was edited outside Mod Maker; it was not overwritten:\n" + destination);
                if (!oldHash.equals(newHash)) {
                    if (!hash(Files.readAllBytes(destination)).equals(oldHash))
                        throw new IOException("This file was edited outside Mod Maker; it was not overwritten:\n" + destination);
                    writes.put(destination, entry.getValue());
                }
            }
        }
        Map<String, String> nextTextureHashes = new HashMap<>(state.textureHashes);
        for (Entry entry : state.entries) {
            Path destination = root.resolve(texturePath(state, entry));
            byte[] pending = pendingTextures.get(entry.id());
            String oldHash = state.textureHashes.get(entry.id());
            if (pending == null) {
                if (oldHash != null && !Files.isRegularFile(destination))
                    throw new IOException("A saved texture is missing: " + destination);
                continue;
            }
            if (oldHash == null && Files.exists(destination))
                throw new IOException("This texture file already exists outside the editor; it was not overwritten:\n" + destination);
            if (oldHash != null && (!Files.isRegularFile(destination) || !hash(Files.readAllBytes(destination)).equals(oldHash)))
                throw new IOException("This texture was changed outside Mod Maker; it was not overwritten:\n" + destination);
            writes.put(destination, pending);
            nextTextureHashes.put(entry.id(), hash(pending));
        }
        Map<String, String> nextSoundHashes = new HashMap<>(state.soundHashes);
        for (var sound : pendingSounds.entrySet()) {
            Path destination = root.resolve(soundPath(state, sound.getKey()));
            String oldHash = state.soundHashes.get(sound.getKey());
            if (oldHash == null && Files.exists(destination)) throw new IOException("Audio file already exists outside Mod Maker: " + destination);
            if (oldHash != null && (!Files.isRegularFile(destination) || !hash(Files.readAllBytes(destination)).equals(oldHash))) throw new IOException("Audio file changed outside Mod Maker: " + destination);
            writes.put(destination, sound.getValue());
            nextSoundHashes.put(sound.getKey(), hash(sound.getValue()));
        }
        for (var entry : state.sounds.entrySet()) for (var choice : entry.getValue().entrySet()) if (choice.getValue().equals("custom")) {
            String key = entry.getKey() + "_" + choice.getKey();
            if (!pendingSounds.containsKey(key) && (!nextSoundHashes.containsKey(key) || !Files.isRegularFile(root.resolve(soundPath(state, key))) || !hash(Files.readAllBytes(root.resolve(soundPath(state, key)))).equals(nextSoundHashes.get(key)))) throw new IOException("Saved audio is missing or changed: " + key);
        }
        Path langFile = root.resolve(langPath(state));
        JsonObject lang = readLang(root, state.modId);
        for (Entry old : savedEntries) {
            String key = old.type() + "." + state.modId + "." + old.id();
            if (!lang.has(key) || !old.name().equals(lang.get(key).getAsString()))
                throw new IOException("The translation for " + old.id() + " was changed outside Mod Maker. Reopen or restore it before saving.");
        }
        Set<String> oldIds = new HashSet<>();
        for (Entry old : savedEntries) {
            oldIds.add(old.id());
            if (state.entries.stream().noneMatch(e -> e.id().equals(old.id()))) lang.remove(old.type() + "." + state.modId + "." + old.id());
        }
        for (Entry entry : state.entries) {
            String key = entry.type() + "." + state.modId + "." + entry.id();
            if (!oldIds.contains(entry.id()) && lang.has(key)) throw new IOException("A translation already exists for " + entry.id() + "; it was not overwritten.");
            lang.addProperty(key, entry.name());
        }
        byte[] language = (JSON.toJson(lang) + "\n").getBytes(StandardCharsets.UTF_8);
        if (!Files.isRegularFile(langFile) || !MessageDigest.isEqual(Files.readAllBytes(langFile), language)) writes.put(langFile, language);
        Map<String, String> nextBaselines = new HashMap<>(state.baselines);
        for (var entry : generated.entrySet()) if (!entry.getKey().equals(langPath(state))) nextBaselines.put(entry.getKey(), hash(entry.getValue()));
        State next = new State();
        next.name = state.name; next.modId = state.modId; next.packageName = state.packageName;
        next.description = state.description; next.entries = new ArrayList<>(state.entries); next.baselines = nextBaselines;
        next.textureHashes = nextTextureHashes;
        next.sounds = state.sounds; next.soundHashes = nextSoundHashes; next.tabs = state.tabs;
        next.vanillaTabs = state.vanillaTabs; next.interactions = state.interactions; next.blockAttributes = state.blockAttributes; next.guis = state.guis;
        byte[] metadata = (JSON.toJson(next) + "\n").getBytes(StandardCharsets.UTF_8);
        writes.put(meta, metadata);
        Map<Path, byte[]> before = new LinkedHashMap<>();
        try {
            for (var entry : writes.entrySet()) {
                Path path = entry.getKey();
                before.put(path, Files.exists(path) ? Files.readAllBytes(path) : null);
                atomicWrite(path, entry.getValue());
            }
        } catch (IOException ex) {
            List<Map.Entry<Path, byte[]>> changes = new ArrayList<>(before.entrySet());
            java.util.Collections.reverse(changes);
            for (var change : changes) try {
                if (change.getValue() == null) Files.deleteIfExists(change.getKey());
                else atomicWrite(change.getKey(), change.getValue());
            } catch (IOException rollback) { ex.addSuppressed(rollback); }
            throw new IOException("Could not save the project. Original files were restored where possible: " + ex.getMessage(), ex);
        }
        state = next;
        savedEntries = List.copyOf(next.entries);
        metadataHash = hash(metadata);
        pendingTextures.clear();
        pendingSounds.clear();
        savedSettings = settingsSnapshot();
    }

    private void verifyInitializer() throws IOException {
        try {
            JsonObject fabric = JsonParser.parseString(Files.readString(root.resolve("src/main/resources/fabric.mod.json"))).getAsJsonObject();
            validateState(state, fabric);
            boolean found = false;
            for (var entry : fabric.getAsJsonObject("entrypoints").getAsJsonArray("main")) {
                if (entry.isJsonPrimitive() && entry.getAsString().equals(state.packageName + ".MainMod")) found = true;
            }
            Path main = root.resolve("src/main/java").resolve(state.packageName.replace('.', '/')).resolve("MainMod.java");
            if (!found || !Files.readString(main).contains("ModContent.initialize();"))
                throw new IOException("The project's initializer was changed outside Mod Maker; content would not load. No files were changed.");
        } catch (RuntimeException ex) {
            throw new IOException("The project's Fabric metadata is invalid. No files were changed.", ex);
        }
    }

    private static Map<String, byte[]> render(State s) throws IOException {
        return render(s, s.textureHashes.keySet());
    }
    private static Map<String, byte[]> render(State s, Set<String> textured) throws IOException {
        Path temp = Files.createTempDirectory("modmaker-render-");
        try {
            List<String> items = s.entries.stream().filter(e -> e.type().equals("item")).map(Entry::id).toList();
            List<String> blocks = s.entries.stream().filter(e -> e.type().equals("block")).map(Entry::id).toList();
            Path stage = FabricProjectGenerator.create(temp, s.name, s.modId, s.packageName, s.description, items, blocks);
            Map<String, byte[]> result = new LinkedHashMap<>();
            addTree(result, stage, stage.resolve("src/main/resources/assets").resolve(s.modId));
            addTree(result, stage, stage.resolve("src/main/resources/data").resolve(s.modId));
            for (Entry entry : s.entries) if (textured.contains(entry.id())) {
                String reference = s.modId + ":" + entry.type() + "/" + entry.id();
                String model = entry.type().equals("item")
                        ? "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"" + reference + "\"}}\n"
                        : "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"" + reference + "\"}}\n";
                result.put(modelPath(s, entry), model.getBytes(StandardCharsets.UTF_8));
            }
            String code = contentPath(s);
            result.put(code, Files.readAllBytes(stage.resolve(code)));
            SoundAndTabGenerator.apply(result, code, s.modId, s.entries, s.sounds, s.tabs, s.vanillaTabs, !s.soundHashes.isEmpty() || s.baselines.containsKey("src/main/resources/assets/" + s.modId + "/sounds.json"));
            String interactionsPath = "src/main/java/" + s.packageName.replace('.', '/') + "/InteractionRules.java";
            boolean previous = s.baselines.containsKey(interactionsPath);
            InteractionGenerator.apply(result, code, s.packageName, s.modId, s.entries, s.interactions, s.guis, previous);
            BlockAttributeGenerator.apply(result, code, s.blockAttributes);
            String client = "src/client/java/" + s.packageName.replace('.', '/') + "/MainModClient.java";
            if (InteractionGenerator.enabled(s.interactions, previous)) {
                String source = Files.readString(stage.resolve(client), StandardCharsets.UTF_8);
                source = source.replace("    public void onInitializeClient() {\n", "    public void onInitializeClient() {\n        InteractionKeys.initialize();\n");
                result.put(client, source.getBytes(StandardCharsets.UTF_8));
            }
            return result;
        } finally {
            try (Stream<Path> paths = Files.walk(temp)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
            }
        }
    }
    private static void addTree(Map<String, byte[]> target, Path root, Path tree) throws IOException {
        if (!Files.exists(tree)) return;
        try (Stream<Path> paths = Files.walk(tree)) {
            for (Path p : paths.filter(Files::isRegularFile).sorted().toList())
                target.put(root.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
        }
    }
    private static JsonObject readLang(Path root, String id) throws IOException {
        Path path = root.resolve("src/main/resources/assets/" + id + "/lang/en_us.json");
        if (!Files.exists(path)) return new JsonObject();
        try { return JsonParser.parseString(Files.readString(path)).getAsJsonObject(); }
        catch (RuntimeException ex) { throw new IOException("Cannot read existing translations; they were not overwritten.", ex); }
    }
    private static String contentPath(State s) { return "src/main/java/" + s.packageName.replace('.', '/') + "/ModContent.java"; }
    private static String langPath(State s) { return "src/main/resources/assets/" + s.modId + "/lang/en_us.json"; }
    private static String modelPath(State s, Entry e) { return "src/main/resources/assets/" + s.modId + "/models/" + e.type() + "/" + e.id() + ".json"; }
    private static String texturePath(State s, Entry e) { return "src/main/resources/assets/" + s.modId + "/textures/" + e.type() + "/" + e.id() + ".png"; }
    private static String soundPath(State s, String key) { return "src/main/resources/assets/" + s.modId + "/sounds/modmaker/" + key + ".ogg"; }
    private static String hash(byte[] bytes) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private static void atomicWrite(Path path, byte[] bytes) throws IOException {
        Files.createDirectories(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(), ".modmaker-write-", ".tmp");
        try {
            Files.write(tmp, bytes);
            try { Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
}
