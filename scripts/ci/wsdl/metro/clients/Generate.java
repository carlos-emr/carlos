/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
import com.sun.tools.ws.WsImport;
import java.nio.file.Path;
import java.util.Locale;

/** Generate independent packages because the contracts share a target namespace and type names. */
public final class Generate {
    public static void main(String[] args) throws Throwable {
        if (args.length != 14) throw new IllegalArgumentException("Expected output directory and 13 published WSDLs");
        for (int i = 1; i < args.length; i++) {
            String name = Path.of(args[i]).getFileName().toString().replace("Service.wsdl", "");
            int result = WsImport.doMain(new String[]{"-quiet", "-Xnocompile", "-s", args[0],
                    "-p", "clients." + name.toLowerCase(Locale.ROOT), args[i]});
            if (result != 0) throw new IllegalStateException("Could not generate client for " + name);
        }
    }
}
