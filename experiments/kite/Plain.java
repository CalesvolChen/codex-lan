package lan.codex.mobile;

import java.nio.charset.StandardCharsets;

public class Plain {
    public static void main(String[] args) throws Exception {
        String draft = new String(System.in.readAllBytes(), StandardCharsets.UTF_8);
        System.out.write(HandoffText.plain(draft).getBytes(StandardCharsets.UTF_8));
    }
}
