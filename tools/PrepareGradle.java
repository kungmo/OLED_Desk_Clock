import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

class PrepareGradle {
    private static final URI SOURCE = URI.create(
            "https://raw.githubusercontent.com/gradle/gradle/v8.13.0/gradle/wrapper/gradle-wrapper.jar");
    private static final String SHA256 =
            "81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f";

    public static void main(String[] args) {
        try {
            prepare(Path.of(args[0]));
        } catch (Exception error) {
            String detail = error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage();
            System.err.println("Could not prepare the official Gradle wrapper: " + detail);
            System.exit(1);
        }
    }

    private static void prepare(Path target) throws Exception {
        if (Files.isRegularFile(target) && verified(Files.readAllBytes(target))) {
            return;
        }
        System.out.println("Downloading and verifying the official Gradle 8.13 wrapper...");
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(SOURCE)
                .timeout(Duration.ofSeconds(60)).build();
        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " from " + SOURCE);
        }
        if (!verified(response.body())) {
            throw new IOException("The downloaded JAR does not match Gradle's SHA-256 checksum.");
        }
        Path temp = Files.createTempFile(target.getParent(), "wrapper-", ".tmp");
        try {
            Files.write(temp, response.body());
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static boolean verified(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        return SHA256.equals(HexFormat.of().formatHex(digest));
    }
}
