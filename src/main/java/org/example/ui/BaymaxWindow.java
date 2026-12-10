package org.example.ui;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.UIScale;
import org.example.Baymax;
import org.example.BaymaxListener;
import org.example.audio.AudioLevels;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JTextPane;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

/**
 * La fenêtre de Baymax : son visage animé, ce qu'il fait, la conversation écrite, et une
 * zone pour lui écrire. Le micro peut être coupé d'un clic.
 */
public final class BaymaxWindow implements BaymaxListener {

    private static final Color TEXT = new Color(0x2A2A2E);
    private static final Color MUTED = new Color(0x8A8A90);
    private static final Color USER = new Color(0x2F6FB0);
    private static final Color ERROR = new Color(0xB03A2E);

    private final AudioLevels levels;
    private final JFrame frame = new JFrame("Baymax");
    private final FacePanel face;
    private final JLabel status = new JLabel(" ", SwingConstants.CENTER);
    private final LevelMeter meter;
    private final JTextPane transcript = new JTextPane();
    private final JTextField input = new JTextField();
    private final JButton send = new JButton("Envoyer");
    private final JToggleButton micButton = new JToggleButton("Micro activé", true);

    private volatile State state = State.LOADING;
    private boolean hasMic;
    private Baymax baymax;
    private Runnable onClose = () -> System.exit(0);

    /** Crée et affiche la fenêtre (depuis n'importe quel thread). */
    public static BaymaxWindow open(AudioLevels levels) throws Exception {
        BaymaxWindow[] window = new BaymaxWindow[1];
        SwingUtilities.invokeAndWait(() -> {
            FlatLightLaf.setup();
            UIManager.put("Component.arc", 14);
            UIManager.put("Button.arc", 999);
            UIManager.put("TextComponent.arc", 999);
            window[0] = new BaymaxWindow(levels);
            window[0].frame.setVisible(true);
            window[0].input.requestFocusInWindow();
        });
        return window[0];
    }

    private BaymaxWindow(AudioLevels levels) {
        this.levels = levels;
        this.face = new FacePanel(levels);
        this.meter = new LevelMeter(levels);

        // Écran HiDPI : FlatLaf agrandit ses composants ; toutes nos tailles passent par scale().
        Font base = UIManager.getFont("defaultFont");
        status.setForeground(MUTED);
        status.setFont(base.deriveFont(Font.PLAIN, base.getSize2D() * 1.05f));
        status.setAlignmentX(Component.CENTER_ALIGNMENT);
        meter.setAlignmentX(Component.CENTER_ALIGNMENT);

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.setBackground(Color.WHITE);
        top.add(face);
        top.add(status);
        top.add(Box.createVerticalStrut(scale(6)));
        top.add(meter);
        top.add(Box.createVerticalStrut(scale(10)));

        transcript.setEditable(false);
        transcript.setBackground(new Color(0xF7F7F8));
        transcript.setBorder(BorderFactory.createEmptyBorder(scale(12), scale(14), scale(12), scale(14)));
        transcript.setFont(base);
        JScrollPane scroll = new JScrollPane(transcript);
        scroll.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, new Color(0xE6E6E8)));

        input.putClientProperty("JTextField.placeholderText", "Écrire à Baymax…");
        input.setEnabled(false);
        send.setEnabled(false);
        micButton.setEnabled(false);
        input.addActionListener(e -> sendTyped());
        send.addActionListener(e -> sendTyped());
        micButton.addActionListener(e -> {
            boolean on = micButton.isSelected();
            micButton.setText(on ? "Micro activé" : "Micro coupé");
            if (baymax != null) baymax.setMicEnabled(on);
        });

        JPanel bottom = new JPanel(new BorderLayout(scale(8), 0));
        bottom.setBackground(Color.WHITE);
        bottom.setBorder(BorderFactory.createEmptyBorder(scale(10), scale(12), scale(12), scale(12)));
        JPanel buttons = new JPanel(new BorderLayout(scale(8), 0));
        buttons.setOpaque(false);
        buttons.add(send, BorderLayout.WEST);
        buttons.add(micButton, BorderLayout.EAST);
        bottom.add(input, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Color.WHITE);
        root.add(top, BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);

        frame.setContentPane(root);
        frame.setIconImages(List.of(FacePanel.icon(16), FacePanel.icon(32), FacePanel.icon(64), FacePanel.icon(128)));
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onClose.run();
            }
        });
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(scale(480), screen.width), Math.min(scale(660), screen.height * 9 / 10));
        frame.setMinimumSize(new Dimension(scale(360), scale(480)));
        frame.setLocationRelativeTo(null);

        new Timer(100, e -> status.setText(statusText())).start();
    }

    /** Branche la fenêtre sur le moteur une fois les modèles chargés. */
    public void connect(Baymax engine, boolean microphoneAvailable) {
        SwingUtilities.invokeLater(() -> {
            baymax = engine;
            hasMic = microphoneAvailable;
            input.setEnabled(true);
            send.setEnabled(true);
            micButton.setEnabled(microphoneAvailable);
            if (!microphoneAvailable) micButton.setText("Pas de micro");
            input.requestFocusInWindow();
        });
    }

    /** Action à la fermeture de la fenêtre (par défaut : quitter). */
    public void onClose(Runnable action) {
        onClose = action;
    }

    public void close() {
        SwingUtilities.invokeLater(frame::dispose);
    }

    private void sendTyped() {
        String text = input.getText().strip();
        if (text.isEmpty() || baymax == null) return;
        input.setText("");
        baymax.send(text);
    }

    private String statusText() {
        boolean speaking = levels.speaking();
        return switch (state) {
            case LOADING -> speaking ? " " : "Je me réveille…";
            case LISTENING -> speaking ? " " : hasMic ? "Je vous écoute" : "Écrivez-moi";
            case HEARING -> "Je vous entends…";
            case THINKING -> speaking ? " " : "Je réfléchis…";
            case MIC_OFF -> speaking ? " " : "Micro coupé : écrivez-moi";
            case OFF -> "À bientôt";
        };
    }

    // ---- BaymaxListener : appelé depuis le moteur, on repasse sur le thread de l'interface ----

    @Override
    public void onState(State newState) {
        state = newState;
        face.setState(newState);
        SwingUtilities.invokeLater(() -> {
            meter.setActive(newState == State.HEARING);
            meter.setVisible(newState != State.MIC_OFF && newState != State.OFF);
            if (newState == State.OFF) {
                input.setEnabled(false);
                send.setEnabled(false);
                micButton.setEnabled(false);
            }
        });
    }

    @Override
    public void onUserMessage(String text, boolean spoken) {
        SwingUtilities.invokeLater(() -> {
            paragraph();
            append("Vous  ", style(USER, true, false));
            append(text, style(TEXT, false, false));
        });
    }

    @Override
    public void onIgnored(String text) {
        SwingUtilities.invokeLater(() -> {
            paragraph();
            append("(entendu sans mot d'éveil : « " + text + " »)", style(MUTED, false, true));
        });
    }

    @Override
    public void onAnswerStart() {
        SwingUtilities.invokeLater(() -> {
            paragraph();
            append("Baymax  ", style(FacePanel.INK, true, false));
        });
    }

    @Override
    public void onAnswerToken(String token) {
        SwingUtilities.invokeLater(() -> append(token, style(TEXT, false, false)));
    }

    @Override
    public void onInfo(String message) {
        SwingUtilities.invokeLater(() -> {
            paragraph();
            append(message, style(MUTED, false, true));
        });
    }

    @Override
    public void onError(String message) {
        SwingUtilities.invokeLater(() -> {
            paragraph();
            append(message, style(ERROR, false, false));
        });
    }

    private void paragraph() {
        if (transcript.getDocument().getLength() > 0) append("\n\n", style(TEXT, false, false));
    }

    private void append(String text, SimpleAttributeSet style) {
        StyledDocument doc = transcript.getStyledDocument();
        try {
            doc.insertString(doc.getLength(), text, style);
        } catch (BadLocationException e) {
            throw new IllegalStateException(e);
        }
        transcript.setCaretPosition(doc.getLength());
    }

    private static SimpleAttributeSet style(Color color, boolean bold, boolean italic) {
        SimpleAttributeSet set = new SimpleAttributeSet();
        StyleConstants.setForeground(set, color);
        StyleConstants.setBold(set, bold);
        StyleConstants.setItalic(set, italic);
        return set;
    }

    private static int scale(int pixels) {
        return UIScale.scale(pixels);
    }

    /** Petite jauge du niveau du micro : bleue quand Baymax entend quelqu'un parler. */
    private static final class LevelMeter extends JComponent {
        private final AudioLevels levels;
        private double shown;
        private boolean active;

        LevelMeter(AudioLevels levels) {
            this.levels = levels;
            Dimension size = new Dimension(scale(180), scale(6));
            setPreferredSize(size);
            setMaximumSize(size);
            setToolTipText("Niveau du micro");
            new Timer(33, e -> {
                float rms = levels.input();
                double target = rms <= 1e-6 ? 0 : Math.clamp((20 * Math.log10(rms) + 60) / 45, 0, 1);
                shown += (target - shown) * 0.35;
                repaint();
            }).start();
        }

        void setActive(boolean value) {
            active = value;
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g.setColor(new Color(0xECECEE));
            g.fill(new RoundRectangle2D.Double(0, 0, w, h, h, h));
            g.setColor(active ? new Color(0x3B82C4) : new Color(0xB8B8BE));
            g.fill(new RoundRectangle2D.Double(0, 0, Math.max(h, w * shown), h, h, h));
            g.dispose();
        }
    }
}
