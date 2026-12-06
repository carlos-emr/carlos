import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import io.github.carlos_emr.carlos.app.LogoutBroadcastFilter;
public class RenderHeartbeat {
    public static void main(String[] args) throws Exception {
        var make = LogoutBroadcastFilter.class.getDeclaredMethod("buildScript", String.class, Locale.class, String.class);
        make.setAccessible(true);
        var script = (String) make.invoke(new LogoutBroadcastFilter(), "/carlos", Locale.ENGLISH, "");
        if (!script.contains("SessionHeartbeat") || !script.endsWith("</script>")) throw new IllegalStateException();
        Files.writeString(Path.of(args[0]), script);
    }
}
