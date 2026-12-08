package com.caredesk.caredeskdesktop;

import org.openpnp.capture.OpenPnpCapture;
import org.openpnp.capture.CaptureDevice;
import org.openpnp.capture.CaptureFormat;
import org.openpnp.capture.CaptureStream;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

public class CameraHardwareTest {

    public static void main(String[] args) throws Exception {

        OpenPnpCapture capture = new OpenPnpCapture();

        try {
            List<CaptureDevice> devices = capture.getDevices();

            System.out.println("Cameras found: " + devices.size());

            if (devices.isEmpty()) {
                System.out.println("No camera detected.");
                return;
            }

            for (int i = 0; i < devices.size(); i++) {
                CaptureDevice device = devices.get(i);

                System.out.println("\nCamera " + i + ": " + device.getName());

                List<CaptureFormat> formats = device.getFormats();

                for (CaptureFormat format : formats) {
                    System.out.println("  Format: " + format);
                }
            }

            CaptureDevice camera = devices.get(0);

            if (camera.getFormats().isEmpty()) {
                System.out.println("The camera has no supported formats.");
                return;
            }

            CaptureFormat format = camera.getFormats().get(0);

            System.out.println("\nOpening camera: " + camera.getName());

            CaptureStream stream = camera.openStream(format);

            try {
                System.out.println("Capturing image...");

                BufferedImage image = stream.capture();

                if (image == null) {
                    System.out.println("No image was captured.");
                    return;
                }

                File output = new File("target/webcam-test.jpg");
                output.getParentFile().mkdirs();

                ImageIO.write(image, "jpg", output);

                System.out.println("Capture successful!");
                System.out.println("Image dimensions: "
                        + image.getWidth() + "x" + image.getHeight());
                System.out.println("Saved to: " + output.getAbsolutePath());

            } finally {
                stream.close();
            }
        }finally {
            capture.close();
        }
    }
}