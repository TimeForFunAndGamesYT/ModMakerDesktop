package com.modmaker.modmaker;

import java.io.ByteArrayInputStream;
import javafx.application.ConditionalFeature;
import javafx.application.Platform;
import javafx.scene.AmbientLight;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.PerspectiveCamera;
import javafx.scene.PointLight;
import javafx.scene.SceneAntialiasing;
import javafx.scene.SubScene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Box;
import javafx.scene.transform.Rotate;

/** Creates a pixel-sharp item preview or an angled, textured block preview. */
final class TexturePreview {
    private TexturePreview() {}

    static Node create(String type, byte[] png) {
        if (png == null) {
            Label empty = new Label("No custom PNG yet\nDrop one here or choose a file");
            empty.setStyle("-fx-text-fill: #d5dce5; -fx-text-alignment: center; -fx-font-size: 14px;");
            return empty;
        }
        Image image = new Image(new ByteArrayInputStream(png));
        if (image.isError() || image.getPixelReader() == null) throw new IllegalArgumentException("The texture image could not be displayed.");
        if ("item".equals(type)) {
            // Pre-scale explicitly: some JavaFX graphics backends blur ImageView scaling even with smooth=false.
            ImageView view = new ImageView(scaleNearest(image, 224, 224));
            view.setSmooth(false);
            return view;
        }
        return Platform.isSupported(ConditionalFeature.SCENE3D) ? cube3d(image) : cubeFallback(image);
    }

    private static Node cube3d(Image image) {
        Box cube = new Box(160, 160, 160);
        PhongMaterial material = new PhongMaterial(Color.WHITE);
        material.setDiffuseMap(upscaleNearest(image));
        cube.setMaterial(material);
        cube.getTransforms().addAll(new Rotate(22, Rotate.X_AXIS), new Rotate(-35, Rotate.Y_AXIS));
        AmbientLight ambient = new AmbientLight(Color.color(0.70, 0.70, 0.70));
        PointLight light = new PointLight(Color.WHITE);
        light.setTranslateX(-250); light.setTranslateY(-300); light.setTranslateZ(-350);
        Group group = new Group(cube, ambient, light);
        SubScene scene = new SubScene(group, 300, 270, true, SceneAntialiasing.BALANCED);
        scene.setFill(Color.web("#242b35"));
        PerspectiveCamera camera = new PerspectiveCamera(true);
        camera.setNearClip(0.1); camera.setFarClip(2000); camera.setTranslateZ(-550);
        scene.setCamera(camera);
        return scene;
    }

    private static Image scaleNearest(Image source, int outWidth, int outHeight) {
        int width = (int) source.getWidth(), height = (int) source.getHeight();
        WritableImage result = new WritableImage(outWidth, outHeight);
        PixelReader pixels = source.getPixelReader();
        for (int y = 0; y < outHeight; y++) for (int x = 0; x < outWidth; x++)
            result.getPixelWriter().setArgb(x, y, pixels.getArgb(x * width / outWidth, y * height / outHeight));
        return result;
    }

    // Enlarging with nearest-neighbour sampling keeps small Minecraft pixels crisp on the 3D material.
    private static Image upscaleNearest(Image source) {
        int width = (int) source.getWidth(), height = (int) source.getHeight();
        int scale = Math.max(1, 256 / Math.max(width, height));
        if (scale == 1) return source;
        WritableImage result = new WritableImage(width * scale, height * scale);
        PixelReader pixels = source.getPixelReader();
        for (int y = 0; y < height * scale; y++) for (int x = 0; x < width * scale; x++)
            result.getPixelWriter().setArgb(x, y, pixels.getArgb(x / scale, y / scale));
        return result;
    }

    // JavaFX's software pipeline may not support SCENE3D; show the same texture on an isometric cube instead.
    private static Node cubeFallback(Image image) {
        Canvas canvas = new Canvas(300, 270);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.setImageSmoothing(false);
        face(g, image, 150, 20, 105, 55, -105, 55, 0.00);
        face(g, image, 45, 75, 105, 55, 0, 110, 0.25);
        face(g, image, 150, 130, 105, -55, 0, 110, 0.38);
        return canvas;
    }
    private static void face(GraphicsContext g, Image image, double x, double y,
                             double ax, double ay, double bx, double by, double shade) {
        g.save();
        g.transform(ax, ay, bx, by, x, y);
        g.drawImage(image, 0, 0, 1, 1);
        if (shade > 0) {
            g.setFill(Color.color(0, 0, 0, shade));
            g.fillRect(0, 0, 1, 1);
        }
        g.restore();
    }
}
