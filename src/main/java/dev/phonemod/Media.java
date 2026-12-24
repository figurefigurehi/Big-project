package dev.phonemod;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

public class Media {
    private static int counter;

    public record Picture(Identifier id, int width, int height) {
        public void release() {
            Minecraft.getInstance().getTextureManager().release(id);
        }
    }

    public static Picture load(String base64) {
        return load(base64, Identifier.fromNamespaceAndPath("phonemod", "img/" + counter++));
    }

    public static Picture load(String base64, Identifier id) {
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
                if (!readers.hasNext()) return null;
                ImageReader reader = readers.next();
                reader.setInput(in);
                // refuse huge images before decoding them
                if (reader.getWidth(0) > 1024 || reader.getHeight(0) > 1024) return null;
                BufferedImage img = reader.read(0);
                NativeImage out = new NativeImage(img.getWidth(), img.getHeight(), false);
                for (int y = 0; y < img.getHeight(); y++)
                    for (int x = 0; x < img.getWidth(); x++) out.setPixel(x, y, img.getRGB(x, y));
                Minecraft.getInstance().getTextureManager()
                        .register(id, new DynamicTexture(id::toString, out));
                return new Picture(id, img.getWidth(), img.getHeight());
            }
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    /** Packets are small, so shrink the picture until it fits. */
    private static String jpeg(BufferedImage img) {
        try {
            while (true) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ImageIO.write(img, "jpg", out);
                String data = Base64.getEncoder().encodeToString(out.toByteArray());
                if (data.length() <= 30_000) return data;
                int w = Math.max(1, img.getWidth() * 3 / 4);
                int h = Math.max(1, img.getHeight() * 3 / 4);
                BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                small.createGraphics().drawImage(img, 0, 0, w, h, null);
                img = small;
            }
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public static String encode(NativeImage src, int maxWidth) {
        int w = Math.min(maxWidth, src.getWidth());
        int h = Math.max(1, src.getHeight() * w / src.getWidth());
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                img.setRGB(x, y, src.getPixel(x * src.getWidth() / w, y * src.getHeight() / h));
        return jpeg(img);
    }

    /** The newest F2 screenshot, shrunk for sending. */
    public static String latestScreenshot() {
        try {
            File dir = new File(Minecraft.getInstance().gameDirectory, "screenshots");
            File[] files = dir.listFiles((d, n) -> n.endsWith(".png"));
            if (files == null || files.length == 0) return null;
            File newest = Arrays.stream(files).max((a, b) -> Long.compare(a.lastModified(), b.lastModified())).get();
            BufferedImage src = ImageIO.read(newest);
            int w = Math.min(320, src.getWidth());
            int h = Math.max(1, Math.min(1024, src.getHeight() * w / src.getWidth()));
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            img.createGraphics().drawImage(src, 0, 0, w, h, null);
            return jpeg(img);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }
}
