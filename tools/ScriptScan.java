import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Bytecodescan voor community-scripts (DjuRSBot). Een scriptjar draait zonder afscherming in de client, dus alles wat
 * een script mag aanroepen staat hier op een allow-list: eigen klassen, de publieke djurs-API (min. een paar
 * gevaarlijke leden), en een beperkt deel van de JDK. Geen reflectie, geen bestanden, geen netwerk, geen processen,
 * geen eigen classloaders, geen native code, geen djurs.internal.
 *
 * <p>Gebruik (JDK 21, zonder te compileren): {@code java ScriptScan.java <jar of map met .class-bestanden> ...}
 * Exit 0 = toegestaan (eventueel met waarschuwingen), 1 = geweigerd, 2 = gebruik/leesfout.
 *
 * <p>De bron van deze scanner staat in de DjuRSBot-repo (native/community/ScriptScan.java); de kopie in de
 * community-repo is alleen voor de controle op GitHub. Bij het uitbrengen draait altijd de versie uit de DjuRSBot-repo.
 *
 * <p>Regels: {@code pakket/} (voorvoegsel), {@code pakket/Klasse} (klasse), {@code Klasse#} (alle leden),
 * {@code Klasse#naam} (leden met die naam), {@code Klasse#naam(desc} of {@code Klasse#naam:desc} (precies). De meest
 * specifieke regel wint. Een lid zonder eigen regel volgt de regel van zijn klasse.
 */
public final class ScriptScan {
    private ScriptScan() {
    }

    enum Verdict { ALLOW, WARN, DENY }

    private record Rule(Verdict verdict, String why) {}

    private static final Map<String, Rule> RULES = new LinkedHashMap<>();

    private static void allow(String... keys) {
        for (String k : keys) RULES.put(k, new Rule(Verdict.ALLOW, ""));
    }

    private static void deny(String why, String... keys) {
        for (String k : keys) RULES.put(k, new Rule(Verdict.DENY, why));
    }

    private static void warn(String why, String... keys) {
        for (String k : keys) RULES.put(k, new Rule(Verdict.WARN, why));
    }

    static {
        // ---- java.lang ----
        allow("java/lang/");
        deny("reflection", "java/lang/reflect/");
        allow("java/lang/reflect/Array#newInstance", "java/lang/reflect/Array");   // generieke arrays
        deny("method handles / reflection", "java/lang/invoke/");
        deny("runtime bootstraps only via the compiler", "java/lang/runtime/");
        deny("native memory (FFM)", "java/lang/foreign/");
        deny("instrumentation", "java/lang/instrument/");
        deny("JVM management", "java/lang/management/");
        deny("processes and the JVM", "java/lang/Runtime", "java/lang/ProcessBuilder", "java/lang/ProcessBuilder$Redirect",
                "java/lang/Process", "java/lang/ProcessHandle", "java/lang/ProcessHandle$Info");
        deny("own class loaders", "java/lang/ClassLoader");
        deny("modules", "java/lang/Module", "java/lang/ModuleLayer", "java/lang/ModuleLayer$Controller");
        deny("security manager", "java/lang/SecurityManager");
        deny("constant API (method handles)", "java/lang/constant/");
        // Class: alleen naam/type-vragen en eigen resources
        deny("reflection via Class", "java/lang/Class#");
        allow("java/lang/Class#getName", "java/lang/Class#getSimpleName", "java/lang/Class#getCanonicalName",
                "java/lang/Class#getTypeName", "java/lang/Class#isInstance", "java/lang/Class#cast",
                "java/lang/Class#isAssignableFrom", "java/lang/Class#getEnumConstants", "java/lang/Class#isEnum",
                "java/lang/Class#isArray", "java/lang/Class#isRecord", "java/lang/Class#isInterface",
                "java/lang/Class#getComponentType", "java/lang/Class#getSuperclass", "java/lang/Class#desiredAssertionStatus",
                "java/lang/Class#getResourceAsStream", "java/lang/Class#hashCode", "java/lang/Class#equals",
                "java/lang/Class#toString", "java/lang/Class#getPackageName");
        // System: tijd en arrays wel; omgeving, eigenschappen, exit en native libs niet
        deny("System: only time, arraycopy and output", "java/lang/System#");
        allow("java/lang/System#currentTimeMillis", "java/lang/System#nanoTime", "java/lang/System#arraycopy",
                "java/lang/System#identityHashCode", "java/lang/System#lineSeparator", "java/lang/System#out",
                "java/lang/System#err", "java/lang/System#gc");
        // Threads: een eigen thread loopt buiten ScriptContext (geen stop, geen lognaam): waarschuwen
        warn("own thread: use ScriptContext.wrap, otherwise stop/pause do not work", "java/lang/Thread#<init>",
                "java/lang/Thread#start", "java/lang/Thread#ofPlatform", "java/lang/Thread#ofVirtual",
                "java/lang/Thread#startVirtualThread", "java/lang/Thread$Builder", "java/lang/Thread$Builder$OfPlatform",
                "java/lang/Thread$Builder$OfVirtual");
        deny("class loader/handler of a thread", "java/lang/Thread#getContextClassLoader",
                "java/lang/Thread#setContextClassLoader", "java/lang/Thread#setDefaultUncaughtExceptionHandler",
                "java/lang/Thread#getAllStackTraces", "java/lang/Thread#stop", "java/lang/Thread#suspend",
                "java/lang/Thread#resume");
        deny("JVM hooks", "java/lang/Runtime#");
        // ---- java.util ----
        allow("java/util/");
        deny("writes to the registry/files", "java/util/prefs/");
        deny("loads code", "java/util/ServiceLoader", "java/util/ServiceLoader$Provider", "java/util/spi/");
        deny("logging can write files: use djurs.api.Log", "java/util/logging/");
        deny("jar files", "java/util/jar/");
        deny("opens a file by name", "java/util/Formatter#<init>(Ljava/lang/String;",
                "java/util/Formatter#<init>(Ljava/io/File;", "java/util/Scanner#<init>(Ljava/io/File;",
                "java/util/Scanner#<init>(Ljava/nio/file/Path;");
        warn("own threads: use ScriptContext.wrap, otherwise stop/pause do not work", "java/util/Timer",
                "java/util/concurrent/Executors", "java/util/concurrent/ThreadPoolExecutor",
                "java/util/concurrent/ScheduledThreadPoolExecutor", "java/util/concurrent/ForkJoinPool",
                "java/util/concurrent/CompletableFuture#supplyAsync", "java/util/concurrent/CompletableFuture#runAsync");
        // ---- overige JDK: alleen rekenen, tijd, tekst ----
        allow("java/time/", "java/text/", "java/math/");
        allow("java/nio/ByteBuffer", "java/nio/CharBuffer", "java/nio/IntBuffer", "java/nio/Buffer", "java/nio/ByteOrder",
                "java/nio/charset/StandardCharsets", "java/nio/charset/Charset", "java/nio/BufferUnderflowException",
                "java/nio/BufferOverflowException");
        allow("java/security/MessageDigest", "java/security/NoSuchAlgorithmException");
        // java.io: alleen streams/readers in het geheugen; geen bestanden
        allow("java/io/InputStream", "java/io/OutputStream", "java/io/Reader", "java/io/Writer", "java/io/BufferedReader",
                "java/io/BufferedWriter", "java/io/BufferedInputStream", "java/io/BufferedOutputStream",
                "java/io/InputStreamReader", "java/io/OutputStreamWriter", "java/io/StringReader", "java/io/StringWriter",
                "java/io/CharArrayReader", "java/io/CharArrayWriter", "java/io/ByteArrayInputStream",
                "java/io/ByteArrayOutputStream", "java/io/DataInputStream", "java/io/DataOutputStream",
                "java/io/FilterInputStream", "java/io/FilterOutputStream", "java/io/LineNumberReader",
                "java/io/PushbackReader", "java/io/PrintWriter", "java/io/PrintStream", "java/io/IOException",
                "java/io/UncheckedIOException", "java/io/EOFException", "java/io/Closeable", "java/io/Flushable",
                "java/io/Serializable", "java/io/UnsupportedEncodingException");
        deny("opens a file by name", "java/io/PrintWriter#<init>(Ljava/lang/String;",
                "java/io/PrintWriter#<init>(Ljava/io/File;", "java/io/PrintStream#<init>(Ljava/lang/String;",
                "java/io/PrintStream#<init>(Ljava/io/File;");
        // java.awt: alleen geometrie en kleuren (overlay, klikvlakken)
        allow("java/awt/Point", "java/awt/Rectangle", "java/awt/Polygon", "java/awt/Shape", "java/awt/Color",
                "java/awt/Dimension", "java/awt/geom/");
        allow("java/awt/event/KeyEvent");   // toetscodes (VK_*) voor djurs.api.Keyboard
        // De rest van de JDK (java/net, java/nio/file, java/io/File*, java/awt/Robot, javax, sun, jdk, ...) valt onder
        // "geen regel" = geweigerd.

        // ---- djurs-API ----
        deny("internal client layer", "djurs/internal/");
        allow("djurs/");
        // Gevaarlijke publieke leden (uitwegen uit de regels hierboven), uit de API-audit van 05-12-2026. DENY = geen
        // community-script heeft het nodig; WARN = soms legitiem, de reviewer kijkt ernaar. Zie native/community/README.md.
        deny("files/folders outside script storage",
                "djurs/api/AccountStore#setDirectory", "djurs/api/AccountStore#baseDirectory",
                "djurs/api/AccountStore#accountDirectory", "djurs/script/ScriptOptions#setDirectory",
                "djurs/script/ScriptOptions#file", "djurs/api/I18n#load", "djurs/walker/WalkerData#setLocalDirectory",
                "djurs/walker/WalkerData#loadFrom", "djurs/walker/WalkerData#reload", "djurs/api/Prices#file",
                "djurs/persona/Learner", "djurs/persona/Session#read", "djurs/persona/Session#save",
                "djurs/persona/Session#load", "djurs/api/PlayRecorder#file");
        deny("records the player's own input", "djurs/api/PlayRecorder");
        deny("bypasses bot protection", "djurs/api/ClickGuard#effect", "djurs/api/Actions#setMode",
                "djurs/api/Actions#setDefaultMode", "djurs/api/Keyboard#down", "djurs/api/Keyboard#up",
                "djurs/api/Keyboard#hold", "djurs/api/Mouse#setPhysicalEnabled", "djurs/script/Tempo#setDefaultEnabled",
                "djurs/script/ScriptContext#unbind", "djurs/script/ScriptContext#bind", "djurs/script/ScriptContext#create");
        deny("changes the player's profile", "djurs/api/Persona#setUserPlaying", "djurs/api/Persona#setActivity",
                "djurs/api/Persona#setSamples", "djurs/api/Persona#setLearned", "djurs/api/Persona#newSession");
        deny("controls other scripts or services", "djurs/script/ScriptRunner", "djurs/service/Planner",
                "djurs/service/BreakHandler#<init>", "djurs/service/PersonaService#<init>",
                "djurs/service/RandomEvents#<init>", "djurs/service/WalkerManager#<init>", "djurs/plugin/Plugins#provide",
                "djurs/plugin/Plugins#remove", "djurs/plugin/Plugins#removeOwner", "djurs/plugin/Plugins#clear",
                "djurs/event/EventBus#clear", "djurs/event/EventBus#open", "djurs/script/Pause#clear",
                "djurs/api/Logout#releaseHold", "djurs/walker/Walker#setConfig", "djurs/walker/Walker#setTransportHandler",
                "djurs/walker/Walker#writeLiveConflicts", "djurs/walker/LiveStore#startObserver",
                "djurs/walker/LiveStore#stopObserver", "djurs/walker/LiveStore#observe", "djurs/walker/LiveStore#flush",
                "djurs/api/Progress#start", "djurs/api/Progress#stop", "djurs/api/GeLedger#start",
                "djurs/api/GeLedger#stop", "djurs/api/Camera#shutdown", "djurs/api/ApiHooks",
                "djurs/api/Notify#addListener");
        warn("reviewer: fetches external data via the update server; check sources in @ScriptManifest (only those are allowed at runtime)",
                "djurs/api/WebData");
        warn("reviewer: text to the player's launcher/Discord", "djurs/api/Notify#send");
        warn("reviewer: reads the player's notifications", "djurs/api/Notify#recent");
        warn("reviewer: data to the developer (opt-in, own channel)", "djurs/api/Telemetry#submit",
                "djurs/api/Telemetry#withdraw");
        warn("reviewer: types text (chat to other players?)", "djurs/api/Keyboard#type", "djurs/api/Keyboard#typeAndEnter");
        warn("reviewer: drag does not go through ClickGuard", "djurs/api/Mouse#drag");
        warn("reviewer: global mouse setting (affects other scripts too)", "djurs/api/Mouse#setCombat",
                "djurs/api/Mouse#setSlipChance", "djurs/api/Mouse#setSpeed", "djurs/api/Objects#setRange");
        warn("reviewer: pauses all scripts; the owner must be the script itself", "djurs/script/Pause#request",
                "djurs/script/Pause#halt", "djurs/script/Pause#force");
        warn("reviewer: own events only; never fake API events", "djurs/event/EventBus#post",
                "djurs/event/EventBus#listen");
        warn("reviewer: logout with hold; bound the duration", "djurs/api/Logout#stayLoggedOut");
        warn("reviewer: login (does not respect a hold)", "djurs/api/Login#login");
        warn("reviewer: other accounts/scripts", "djurs/api/Progress#load", "djurs/api/Progress#last",
                "djurs/script/DueTime#set", "djurs/script/DueTime#clear", "djurs/script/ScriptOptions#save",
                "djurs/script/ScriptOptions#apply", "djurs/script/ScriptOptions#set", "djurs/script/ScriptOptions#loadQuietly",
                "djurs/script/ScriptOptions#describe");
        warn("reviewer: postpones/forces Break Handler breaks", "djurs/plugin/BreakService#postpone",
                "djurs/plugin/BreakService#breakNow");
        warn("reviewer: shared walker data", "djurs/walker/DangerZones#learn");
        warn("reviewer: changes game settings", "djurs/api/Settings#toggleNamed");
    }

    /**
     * Minimale API-versie van een script ({@code --min-api <stub.jar> <api-history.txt> <jar of map>}): de hoogste
     * versie uit de geschiedenis over alle API-klassen en -leden die het script gebruikt. Een lid dat via een subklasse
     * wordt aangeroepen, telt met de klasse die het declareert (hiërarchie uit de stub). Uitvoer: {@code min-api N}
     * en het lid dat die versie bepaalt; leden die niet in de geschiedenis staan worden genoemd.
     */
    private static int minApi(Path stub, Path historyFile, Path scriptPath) throws IOException {
        Map<String, Integer> history = new HashMap<>();
        for (String line : Files.readAllLines(historyFile)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            int tab = line.indexOf('\t');
            if (tab > 0) history.put(line.substring(tab + 1).trim(), Integer.parseInt(line.substring(0, tab).trim()));
        }
        Map<String, ClassFile> api = new HashMap<>();
        load(stub, api, new ArrayList<>());
        Map<String, ClassFile> own = new HashMap<>();
        load(scriptPath, own, new ArrayList<>());
        int need = 0;
        String why = "";
        Set<String> unknown = new TreeSet<>();
        for (ClassFile cf : own.values()) {
            Set<String> types = new HashSet<>(cf.classRefs);
            if (cf.superName != null) types.add(cf.superName);
            types.addAll(cf.interfaces);
            for (String t : types) {
                if (!t.startsWith("djurs/") || own.containsKey(t)) continue;
                Integer v = history.get(t);
                if (v == null) unknown.add(t);
                else if (v > need) { need = v; why = t; }
            }
            for (Object[] r : cf.memberRefs) {
                String member = (String) r[1] + r[2];
                for (String target : resolve((String) r[0], member, own)) {
                    if (!target.startsWith("djurs/")) continue;
                    String decl = declaring(api, target, member);
                    if (decl == null) continue;   // van de JDK (Enum.ordinal) of van een eigen interface: geen API
                    String key = decl + "#" + member;
                    Integer v = history.get(key);
                    if (v == null) unknown.add(key);
                    else if (v > need) { need = v; why = key; }
                }
            }
        }
        System.out.println("min-api " + need + (why.isEmpty() ? "" : "  (" + why + ")"));
        for (String u : unknown) System.out.println("not in the API history: " + u);
        return 0;
    }

    /**
     * API-klassen die een script gebruikt ({@code --uses <api.jar> <jar of map>}), één per regel als bronbestand
     * ({@code djurs/api/Bank}; geneste klassen onder hun buitenste klasse). Voor de compat-controle: welke scripts raakt
     * een gewijzigd API-bestand.
     */
    private static int uses(Path apiJar, Path scriptPath) throws IOException {
        Map<String, ClassFile> api = new HashMap<>();
        load(apiJar, api, new ArrayList<>());
        Map<String, ClassFile> own = new HashMap<>();
        load(scriptPath, own, new ArrayList<>());
        Set<String> out = new TreeSet<>();
        for (ClassFile cf : own.values()) {
            Set<String> types = new HashSet<>(cf.classRefs);
            if (cf.superName != null) types.add(cf.superName);
            types.addAll(cf.interfaces);
            for (String t : types) if (t.startsWith("djurs/") && !own.containsKey(t)) out.add(t);
            for (Object[] r : cf.memberRefs) {
                String member = (String) r[1] + r[2];
                for (String target : resolve((String) r[0], member, own)) {
                    if (!target.startsWith("djurs/")) continue;
                    String decl = declaring(api, target, member);
                    if (decl != null) out.add(decl);
                }
            }
        }
        Set<String> files = new TreeSet<>();
        for (String c : out) files.add(c.contains("$") ? c.substring(0, c.indexOf('$')) : c);
        files.forEach(System.out::println);
        return 0;
    }

    /** Klasse in de API-hiërarchie (vanaf {@code owner}) die het lid declareert; {@code null} als geen djurs-klasse dat doet. */
    private static String declaring(Map<String, ClassFile> api, String owner, String member) {
        ArrayList<String> todo = new ArrayList<>(List.of(owner));
        Set<String> done = new HashSet<>();
        for (int i = 0; i < todo.size(); i++) {
            String c = todo.get(i);
            if (!done.add(c)) continue;
            ClassFile cf = api.get(c);
            if (cf == null) continue;
            if (cf.declared.contains(member)) return c;
            if (member.startsWith("<init>")) break;   // constructors erven niet
            if (cf.superName != null) todo.add(cf.superName);
            todo.addAll(cf.interfaces);
        }
        return null;
    }

    /**
     * Controle van de regels zelf tegen een API-jar ({@code --verify-rules <djurs-api(-stub).jar>}): bestaat elke
     * djurs-klasse en elk lid met een naam in een regel echt? Een tikfout in een regel laat anders stil een gat open.
     */
    private static int verifyRules(Path apiJar) throws IOException {
        Map<String, ClassFile> api = new HashMap<>();
        load(apiJar, api, new ArrayList<>());
        int bad = 0;
        for (String key : RULES.keySet()) {
            if (!key.startsWith("djurs/") || key.endsWith("/")) continue;
            int hash = key.indexOf('#');
            String owner = hash < 0 ? key : key.substring(0, hash);
            ClassFile cf = api.get(owner);
            if (cf == null) {
                if (!owner.startsWith("djurs/internal/")) { System.out.println("rule without class: " + key); bad++; }
                continue;
            }
            if (hash < 0 || hash == key.length() - 1) continue;
            String rest = key.substring(hash + 1);
            boolean found = false;
            for (String d : cf.declared) {
                if (rest.contains("(") || rest.contains(":") ? d.startsWith(rest) : d.startsWith(rest + "(") || d.startsWith(rest + ":")) {
                    found = true;
                    break;
                }
            }
            if (!found) { System.out.println("rule without member: " + key); bad++; }
        }
        System.out.println(bad == 0 ? "rules ok" : bad + " rule(s) point to nothing");
        return bad == 0 ? 0 : 1;
    }

    /** Uitkomst voor een sleutel volgens de regels; {@code null} = geen regel (geweigerd). */
    private static Map.Entry<String, Rule> lookup(String owner, String member) {
        if (member != null) {
            // precies (naam + descriptor-voorvoegsel), dan naam, dan alle leden
            String best = null;
            for (String k : RULES.keySet()) {
                if (!k.startsWith(owner + "#")) continue;
                String rest = k.substring(owner.length() + 1);
                boolean match;
                if (rest.isEmpty()) match = true;                                            // Klasse#
                else if (rest.contains("(") || rest.contains(":")) match = member.startsWith(rest); // Klasse#naam(desc
                else match = member.startsWith(rest + "(") || member.startsWith(rest + ":"); // Klasse#naam
                if (match && (best == null || k.length() > best.length())) best = k;
            }
            if (best != null) return Map.entry(best, RULES.get(best));
        }
        if (RULES.containsKey(owner)) return Map.entry(owner, RULES.get(owner));
        String bestPkg = null;
        for (String k : RULES.keySet()) {
            if (k.endsWith("/") && owner.startsWith(k) && (bestPkg == null || k.length() > bestPkg.length())) bestPkg = k;
        }
        return bestPkg == null ? null : Map.entry(bestPkg, RULES.get(bestPkg));
    }

    // ---- class-bestanden lezen ----

    private static final class ClassFile {
        String name;
        String superName;
        final List<String> interfaces = new ArrayList<>();
        final Set<String> classRefs = new HashSet<>();
        /** {eigenaar, naam, descriptor, viaMethodHandle} */
        final List<Object[]> memberRefs = new ArrayList<>();
        final Set<String> declared = new HashSet<>();
        final List<String> nativeMethods = new ArrayList<>();

        static ClassFile read(byte[] bytes) throws IOException {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
            if (in.readInt() != 0xCAFEBABE) throw new IOException("not a class file");
            in.readUnsignedShort();
            in.readUnsignedShort();
            int count = in.readUnsignedShort();
            String[] utf = new String[count];
            int[] tag = new int[count], a = new int[count], b = new int[count];
            for (int i = 1; i < count; i++) {
                tag[i] = in.readUnsignedByte();
                switch (tag[i]) {
                    case 1 -> utf[i] = in.readUTF();
                    case 7, 8, 16, 19, 20 -> a[i] = in.readUnsignedShort();
                    case 3, 4 -> in.readInt();
                    case 5, 6 -> { in.readLong(); i++; }
                    case 9, 10, 11, 12, 17, 18 -> { a[i] = in.readUnsignedShort(); b[i] = in.readUnsignedShort(); }
                    case 15 -> { a[i] = in.readUnsignedByte(); b[i] = in.readUnsignedShort(); }
                    default -> throw new IOException("unknown constant pool tag " + tag[i]);
                }
            }
            Set<Integer> viaHandle = new HashSet<>();
            for (int i = 1; i < count; i++) if (tag[i] == 15) viaHandle.add(b[i]);
            ClassFile cf = new ClassFile();
            for (int i = 1; i < count; i++) {
                if (tag[i] == 7) {
                    String n = utf[a[i]];
                    while (n.startsWith("[")) n = n.substring(1);
                    if (n.startsWith("L") && n.endsWith(";")) n = n.substring(1, n.length() - 1);
                    if (n.length() > 1) cf.classRefs.add(n);
                } else if (tag[i] == 9 || tag[i] == 10 || tag[i] == 11) {
                    String owner = utf[a[a[i]]];
                    // Aanroep op een array (int[].clone()): een lid van Object
                    if (owner.startsWith("[")) owner = "java/lang/Object";
                    int nat = b[i];
                    String sep = tag[i] == 9 ? ":" : "";
                    cf.memberRefs.add(new Object[]{owner, utf[a[nat]], sep + utf[b[nat]], viaHandle.contains(i)});
                }
            }
            in.readUnsignedShort();
            cf.name = utf[a[in.readUnsignedShort()]];
            int sup = in.readUnsignedShort();
            cf.superName = sup == 0 ? null : utf[a[sup]];
            int n = in.readUnsignedShort();
            for (int i = 0; i < n; i++) cf.interfaces.add(utf[a[in.readUnsignedShort()]]);
            for (int kind = 0; kind < 2; kind++) {   // velden, dan methoden
                int m = in.readUnsignedShort();
                for (int i = 0; i < m; i++) {
                    int access = in.readUnsignedShort();
                    String name = utf[in.readUnsignedShort()];
                    String desc = utf[in.readUnsignedShort()];
                    cf.declared.add(kind == 0 ? name + ":" + desc : name + desc);
                    if (kind == 1 && (access & 0x0100) != 0) cf.nativeMethods.add(name + desc);
                    skipAttributes(in);
                }
            }
            return cf;
        }

        private static void skipAttributes(DataInputStream in) throws IOException {
            int n = in.readUnsignedShort();
            for (int i = 0; i < n; i++) {
                in.readUnsignedShort();
                in.skipNBytes(in.readInt() & 0xffffffffL);
            }
        }
    }

    // De compiler maakt voor lambda's, string-samenvoeging, records en switch-patronen method handles naar deze bootstraps.
    private static final Set<String> BOOTSTRAP_OWNERS = Set.of("java/lang/invoke/LambdaMetafactory",
            "java/lang/invoke/StringConcatFactory", "java/lang/runtime/ObjectMethods", "java/lang/runtime/SwitchBootstraps",
            "java/lang/invoke/ConstantBootstraps");
    // Staan in InnerClasses zodra er een lambda is; aanroepen erop blijven geweigerd (dat zijn member refs).
    private static final Set<String> INNERCLASS_ONLY = Set.of("java/lang/invoke/MethodHandles$Lookup",
            "java/lang/invoke/MethodHandles");

    private static final Set<String> RESOURCE_EXT = Set.of("tsv", "txt", "properties", "json", "png", "md", "csv");

    private record Finding(Verdict verdict, String where, String what, String rule, String why) {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.err.println("usage: java ScriptScan.java <jar or folder> ... | --verify-rules <djurs-api.jar>");
            System.exit(2);
        }
        if (args[0].equals("--verify-rules") && args.length == 2) {
            System.exit(verifyRules(Path.of(args[1])));
        }
        if (args[0].equals("--uses") && args.length == 3) {
            System.exit(uses(Path.of(args[1]), Path.of(args[2])));
        }
        if (args[0].equals("--min-api") && args.length == 4) {
            System.exit(minApi(Path.of(args[1]), Path.of(args[2]), Path.of(args[3])));
        }
        boolean denied = false;
        for (String arg : args) {
            Path p = Path.of(arg);
            Map<String, ClassFile> classes = new HashMap<>();
            List<Finding> findings = new ArrayList<>();
            try {
                load(p, classes, findings);
            } catch (IOException e) {
                System.err.println(arg + ": cannot read: " + e.getMessage());
                System.exit(2);
            }
            scan(classes, findings);
            Set<String> seen = new TreeSet<>();
            int deny = 0, warn = 0;
            for (Finding f : findings) {
                String line = f.verdict + "  " + f.where + " -> " + f.what + (f.rule.isEmpty() ? "" : "  [" + f.rule + "]")
                        + (f.why.isEmpty() ? "" : "  " + f.why);
                if (seen.add(line)) {
                    if (f.verdict == Verdict.DENY) deny++; else warn++;
                }
            }
            seen.forEach(System.out::println);
            System.out.println(arg + ": " + classes.size() + " classes, " + deny + " denied, " + warn + " warnings");
            if (deny > 0) denied = true;
        }
        System.exit(denied ? 1 : 0);
    }

    private static void load(Path p, Map<String, ClassFile> classes, List<Finding> findings) throws IOException {
        if (Files.isDirectory(p)) {
            try (Stream<Path> files = Files.walk(p)) {
                for (Path f : (Iterable<Path>) files::iterator) {
                    if (Files.isDirectory(f)) continue;
                    entry(p.relativize(f).toString().replace('\\', '/'), Files.readAllBytes(f), classes, findings);
                }
            }
        } else {
            try (InputStream raw = Files.newInputStream(p); ZipInputStream zip = new ZipInputStream(raw)) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    if (!e.isDirectory()) entry(e.getName(), zip.readAllBytes(), classes, findings);
                }
            }
        }
    }

    private static void entry(String name, byte[] bytes, Map<String, ClassFile> classes, List<Finding> findings) throws IOException {
        if (name.endsWith(".class")) {
            if (name.equals("module-info.class")) {
                findings.add(new Finding(Verdict.DENY, name, "module-info", "", "no modules"));
                return;
            }
            ClassFile cf = ClassFile.read(bytes);
            classes.put(cf.name, cf);
            return;
        }
        if (name.equals("META-INF/MANIFEST.MF")) return;
        if (name.startsWith("META-INF/services/")) {
            findings.add(new Finding(Verdict.DENY, name, "ServiceLoader registration", "", "loads code"));
            return;
        }
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
        if (!RESOURCE_EXT.contains(ext)) {
            findings.add(new Finding(Verdict.DENY, name, "file ." + ext, "",
                    "only " + String.join("/", new TreeSet<>(RESOURCE_EXT)) + " as resources"));
        }
    }

    private static void scan(Map<String, ClassFile> classes, List<Finding> findings) {
        for (ClassFile cf : classes.values()) {
            String where = cf.name;
            for (String forbidden : List.of("java/", "javax/", "jdk/", "sun/", "com/sun/", "djurs/")) {
                if (cf.name.startsWith(forbidden)) {
                    findings.add(new Finding(Verdict.DENY, where, "class in package " + forbidden, "", "use your own package"));
                }
            }
            if (!cf.name.contains("/")) {
                findings.add(new Finding(Verdict.DENY, where, "class without a package", "", "use your own package"));
            }
            for (String m : cf.nativeMethods) {
                findings.add(new Finding(Verdict.DENY, where, "native method " + m, "", "no native code"));
            }
            for (String c : cf.classRefs) {
                // Klasse-items van bootstraps horen bij de method handles van de compiler; aanroepen erop zijn member refs
                if (classes.containsKey(c) || INNERCLASS_ONLY.contains(c) || BOOTSTRAP_OWNERS.contains(c)) continue;
                check(where, c, null, findings);
            }
            for (Object[] r : cf.memberRefs) {
                String owner = (String) r[0], name = (String) r[1], desc = (String) r[2];
                boolean viaHandle = (Boolean) r[3];
                if (viaHandle && BOOTSTRAP_OWNERS.contains(owner)) continue;
                String member = name + desc;
                for (String target : resolve(owner, member, classes)) check(where, target, member, findings);
            }
        }
    }

    /** Eigenaar(s) die een lid echt leveren: eigen klasse = eerste niet-eigen supertypes als het lid daar niet staat. */
    private static Set<String> resolve(String owner, String member, Map<String, ClassFile> classes) {
        Set<String> out = new HashSet<>();
        ArrayList<String> todo = new ArrayList<>(List.of(owner));
        Set<String> done = new HashSet<>();
        while (!todo.isEmpty()) {
            String c = todo.remove(todo.size() - 1);
            if (!done.add(c)) continue;
            ClassFile cf = classes.get(c);
            if (cf == null) { out.add(c); continue; }
            if (cf.declared.contains(member)) continue;   // eigen code: wordt zelf gescand
            if (cf.superName != null) todo.add(cf.superName);
            todo.addAll(cf.interfaces);
        }
        return out;
    }

    private static void check(String where, String owner, String member, List<Finding> findings) {
        Map.Entry<String, Rule> hit = lookup(owner, member);
        String what = member == null ? owner : owner + "#" + member;
        if (hit == null) {
            findings.add(new Finding(Verdict.DENY, where, what, "", "not allowed in community scripts"));
        } else if (hit.getValue().verdict != Verdict.ALLOW) {
            findings.add(new Finding(hit.getValue().verdict, where, what, hit.getKey(), hit.getValue().why));
        }
    }
}
