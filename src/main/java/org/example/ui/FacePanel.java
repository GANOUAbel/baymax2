package org.example.ui;

import org.example.BaymaxListener.State;
import com.formdev.flatlaf.util.UIScale;
import org.example.audio.AudioLevels;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Le visage de Baymax : deux yeux noirs reliés par un trait, sur fond blanc, animé selon ce
 * qu'il fait.
 * <ul>
 *   <li><b>chargement</b> : yeux fermés, respiration lente ;</li>
 *   <li><b>écoute</b> : yeux ouverts, clignements de temps en temps ;</li>
 *   <li><b>vous parlez</b> : ondes bleues qui suivent le volume de votre voix ;</li>
 *   <li><b>réflexion</b> : le regard balaie de gauche à droite ;</li>
 *   <li><b>il parle</b> : les yeux et le trait battent au rythme de sa voix ;</li>
 *   <li><b>éteint</b> : yeux fermés, visage qui pâlit.</li>
 * </ul>
 * Tout est dessiné (pas d'image) et recalculé 60 fois par seconde.
 */
public final class FacePanel extends JComponent {

    static final Color INK = new Color(0x1C1C1E);
    private static final Color WAVE = new Color(0x3B82C4);
    private static final double RIPPLE_LIFE = 1.6;

    private final AudioLevels levels;
    private final long origin = System.nanoTime();
    private volatile State state = State.LOADING;

    // Valeurs animées, modifiées uniquement sur le thread de l'interface.
    private double openness = 0.08;
    private double glance;
    private double input;
    private double output;
    private double fade = 1;
    private double nextBlink = 2;
    private double blinkStart = -1;
    private double lastRipple;
    private final Deque<Double> ripples = new ArrayDeque<>();

    public FacePanel(AudioLevels levels) {
        this.levels = levels;
        setPreferredSize(UIScale.scale(new Dimension(440, 220)));
        setOpaque(true);
        new Timer(16, e -> {
            step();
            repaint();
        }).start();
    }

    public void setState(State state) {
        this.state = state;
    }

    private double now() {
        return (System.nanoTime() - origin) / 1e9;
    }

    private void step() {
        double t = now();
        boolean speaking = levels.speaking();
        input += (loudness(levels.input()) - input) * 0.3;
        output += (loudness(levels.output()) - output) * (speaking ? 0.45 : 0.2);

        double targetOpen = switch (state) {
            case LOADING, OFF -> 0.08;
            case THINKING -> speaking ? 1.0 : 0.78;
            case MIC_OFF -> 0.6;
            default -> 1.0;
        };
        boolean canBlink = state == State.LISTENING || state == State.HEARING || state == State.MIC_OFF
                || (state == State.THINKING && speaking);
        if (canBlink && blinkStart < 0 && t > nextBlink) blinkStart = t;
        if (blinkStart >= 0) {
            if (t - blinkStart < 0.16) {
                targetOpen = 0.08;
            } else {
                blinkStart = -1;
                nextBlink = t + 2.5 + ThreadLocalRandom.current().nextDouble() * 3.5;
            }
        }
        openness += (targetOpen - openness) * (blinkStart >= 0 ? 0.55 : 0.18);

        double targetGlance = state == State.THINKING && !speaking ? Math.sin(t * 2.4) : 0;
        glance += (targetGlance - glance) * 0.08;

        fade += ((state == State.OFF ? 0.22 : 1.0) - fade) * 0.04;

        if (state == State.HEARING && input > 0.15 && t - lastRipple > 0.4) {
            ripples.addLast(t);
            lastRipple = t;
        }
        while (!ripples.isEmpty() && t - ripples.peekFirst() > RIPPLE_LIFE) ripples.removeFirst();
    }

    /** Volume perçu, de 0 (−55 dBFS, silence) à 1 (−15 dBFS, voix forte). */
    private static double loudness(float rms) {
        if (rms <= 1e-6) return 0;
        return Math.clamp((20 * Math.log10(rms) + 55) / 40, 0, 1);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        int w = getWidth();
        int h = getHeight();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);

        double t = now();
        double unit = Math.min(w / 9.0, h / 4.2);
        boolean speaking = levels.speaking();

        // Ondes : Baymax vous entend.
        for (double start : ripples) {
            double age = (t - start) / RIPPLE_LIFE;
            double rx = unit * (3.4 + age * 1.6);
            double ry = unit * (1.2 + age * 0.9);
            int alpha = (int) (110 * (1 - age) * (0.4 + 0.6 * input));
            g.setColor(new Color(WAVE.getRed(), WAVE.getGreen(), WAVE.getBlue(), Math.clamp(alpha, 0, 255)));
            g.setStroke(new BasicStroke((float) Math.max(1.5, unit * 0.06)));
            g.draw(new Ellipse2D.Double(w / 2.0 - rx, h / 2.0 - ry, rx * 2, ry * 2));
        }

        double breathe = 1 + 0.015 * Math.sin(t * 2 * Math.PI / 4.5);
        double pulse = speaking ? 1 + 0.08 * output : state == State.HEARING ? 1 + 0.05 * input : 1;
        double scale = unit * breathe * pulse;
        double cx = w / 2.0 + glance * unit * 0.6;
        double cy = h / 2.0 - (speaking ? Math.abs(Math.sin(t * 8)) * output * unit * 0.06 : 0);

        g.setColor(mix(INK, Color.WHITE, 1 - fade));
        drawFace(g, cx, cy, scale, openness, speaking ? 1 + 0.6 * output : 1);
        g.dispose();
    }

    /**
     * Dessine les deux yeux et le trait qui les relie.
     *
     * @param unit     taille de référence : le visage fait environ 5,3 unités de large
     * @param openness ouverture des yeux, de 0 (fermés) à 1
     * @param line     épaisseur relative du trait
     */
    static void drawFace(Graphics2D g, double cx, double cy, double unit, double openness, double line) {
        double eyeRadius = 0.7 * unit;
        double halfGap = 2.0 * unit;
        double stroke = unit * 0.15 * line;
        // Yeux fermés : un ovale aplati, toujours un peu plus épais que le trait.
        double eyeHeight = Math.max(eyeRadius * 2 * openness, unit * 0.15 * 1.8);
        g.setStroke(new BasicStroke((float) stroke, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(cx - halfGap, cy, cx + halfGap, cy));
        g.fill(new Ellipse2D.Double(cx - halfGap - eyeRadius, cy - eyeHeight / 2, eyeRadius * 2, eyeHeight));
        g.fill(new Ellipse2D.Double(cx + halfGap - eyeRadius, cy - eyeHeight / 2, eyeRadius * 2, eyeHeight));
    }

    /** Icône de la fenêtre : le visage sur un disque blanc. */
    public static BufferedImage icon(int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(0, 0, size - 1, size - 1));
        g.setColor(new Color(0xD0D0D0));
        g.setStroke(new BasicStroke(Math.max(1f, size / 32f)));
        g.draw(new Ellipse2D.Double(0.5, 0.5, size - 2, size - 2));
        g.setColor(INK);
        drawFace(g, size / 2.0, size / 2.0, size / 7.0, 1, 1);
        g.dispose();
        return image;
    }

    private static Color mix(Color a, Color b, double amount) {
        double k = Math.clamp(amount, 0, 1);
        return new Color(
                (int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * k),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * k),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * k));
    }
}
