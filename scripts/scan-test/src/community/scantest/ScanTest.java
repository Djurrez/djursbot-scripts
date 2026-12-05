package community.scantest;

import djurs.script.Script;
import djurs.script.ScriptManifest;

@ScriptManifest(name = "Scan test", version = "1.0", author = "test", description = "must be refused")
public class ScanTest extends Script {
    @Override
    public int loop() {
        new java.io.File("C:/x").delete();
        return -1;
    }
}
