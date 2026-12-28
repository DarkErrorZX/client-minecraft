package ro.mayacraft.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.net.URLConnection;
import java.util.Map;
import net.minecraft.util.HttpUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ro.mayacraft.client.core.NetGuard;

/** Opreste descarcarile cerute de un server spre reteaua locala a jucatorului. */
@Mixin(HttpUtil.class)
abstract class HttpUtilMixin {
    @Redirect(method = "downloadFile", at = @At(value = "INVOKE", target = "Ljava/net/URL;openConnection(Ljava/net/Proxy;)Ljava/net/URLConnection;"))
    private static URLConnection mayacraft$guard(URL url, Proxy proxy, @Local(argsOnly = true) Map<String, String> headers) throws IOException {
        return NetGuard.open(url, proxy, headers);
    }

    /** Jocul porneste iar urmarirea automata; pentru serverele de pe internet am urmat deja redirectionarile, verificate. */
    @Redirect(method = "downloadFile", at = @At(value = "INVOKE", target = "Ljava/net/HttpURLConnection;setInstanceFollowRedirects(Z)V"))
    private static void mayacraft$redirects(HttpURLConnection connection, boolean follow) {
        connection.setInstanceFollowRedirects(follow && NetGuard.localServer());
    }
}
