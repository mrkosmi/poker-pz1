package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.border.EmptyBorder;
import pl.edu.agh.kis.pz1.poker.client.gui.model.ActivityEntry;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;

/**
 * Panel boczny prezentujący chronologiczną historię zdarzeń stołu oraz opcjonalną konsolę
 * do wysyłania surowych ramek protokołu ({@code RAW}).
 */
public final class ActivitySidebarPanel extends JPanel {

    private final DefaultListModel<ActivityEntry> listModel = new DefaultListModel<>();
    private final JList<ActivityEntry> list;
    private final JTextField rawInputField;

    /**
     * Tworzy panel boczny historii zdarzeń i konsoli surowego protokołu.
     *
     * @param onRawSend callback wywoływany po zatwierdzeniu surowej linii protokołu
     */
    public ActivitySidebarPanel(Consumer<String> onRawSend) {
        setLayout(new BorderLayout());
        setPreferredSize(new Dimension(315, 0));
        setBackground(PokerTheme.BG_ELEVATED);
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, PokerTheme.BORDER_SUBTLE));

        // Nagłówek
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(new EmptyBorder(12, 14, 10, 14));
        JLabel title = new JLabel("DZIENNIK STOŁU");
        title.setFont(PokerTheme.uiFont(Font.BOLD, 12.5f));
        title.setForeground(PokerTheme.GOLD_LIGHT);
        header.add(title, BorderLayout.WEST);
        add(header, BorderLayout.NORTH);

        // Lista zdarzeń
        list = new JList<>(listModel);
        list.setBackground(PokerTheme.BG_ELEVATED);
        list.setSelectionBackground(new Color(32, 44, 66));
        list.setCellRenderer(new EntryRenderer());

        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(PokerTheme.BG_ELEVATED);
        scroll.getVerticalScrollBar().setUnitIncrement(14);
        add(scroll, BorderLayout.CENTER);

        // Dolna konsola surowego protokołu (przydatna przy testowaniu / prezentacji)
        JPanel rawPanel = new JPanel(new BorderLayout(6, 6));
        rawPanel.setOpaque(false);
        rawPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, PokerTheme.BORDER_SUBTLE),
                new EmptyBorder(10, 12, 12, 12)));

        JLabel rawLabel = new JLabel("KONSOLA PROTOKOŁU (RAW)");
        rawLabel.setFont(PokerTheme.uiFont(Font.BOLD, 10.5f));
        rawLabel.setForeground(PokerTheme.TEXT_MUTED);

        rawInputField = new JTextField();
        rawInputField.setFont(PokerTheme.monoFont(Font.PLAIN, 12f));
        rawInputField.setBackground(PokerTheme.BG_INPUT);
        rawInputField.setForeground(PokerTheme.TEXT_PRIMARY);
        rawInputField.setCaretColor(PokerTheme.GOLD_LIGHT);
        rawInputField.setToolTipText("Wpisz surową ramkę protokołu i naciśnij Enter");
        rawInputField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(255, 255, 255, 32), 1, true),
                new EmptyBorder(6, 8, 6, 8)));

        Runnable submitRaw = () -> {
            String line = rawInputField.getText().trim();
            if (!line.isEmpty()) {
                rawInputField.setText("");
                onRawSend.accept(line);
            }
        };
        rawInputField.addActionListener(e -> submitRaw.run());

        LuxuryButton sendBtn = new LuxuryButton("Wyślij", LuxuryButton.Variant.GLASS);
        sendBtn.setPreferredSize(new Dimension(72, 32));
        sendBtn.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        sendBtn.addActionListener(e -> submitRaw.run());

        rawPanel.add(rawLabel, BorderLayout.NORTH);
        rawPanel.add(rawInputField, BorderLayout.CENTER);
        rawPanel.add(sendBtn, BorderLayout.EAST);
        add(rawPanel, BorderLayout.SOUTH);
    }

    /**
     * Dodaje nowy wpis na końcu listy i przewija widok do najnowszego zdarzenia.
     *
     * @param entry wpis do dodania
     */
    public void addEntry(ActivityEntry entry) {
        if (entry == null) {
            return;
        }
        listModel.addElement(entry);
        if (listModel.size() > 200) {
            listModel.remove(0);
        }
        int last = listModel.size() - 1;
        if (last >= 0) {
            list.ensureIndexIsVisible(last);
        }
    }

    /**
     * Zwraca, czy pole wprowadzania surowej komendy posiada aktualnie fokus klawiatury.
     *
     * @return {@code true}, gdy użytkownik pisze w konsoli RAW
     */
    public boolean isRawInputFocused() {
        return rawInputField.isFocusOwner();
    }

    private static final class EntryRenderer extends JPanel implements ListCellRenderer<ActivityEntry> {

        private final JLabel metaLabel = new JLabel();
        private final JLabel bodyLabel = new JLabel();

        EntryRenderer() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(255, 255, 255, 14)),
                    new EmptyBorder(7, 12, 7, 12)));
            metaLabel.setFont(PokerTheme.monoFont(Font.BOLD, 10.5f));
            bodyLabel.setFont(PokerTheme.uiFont(Font.PLAIN, 12f));
            bodyLabel.setForeground(PokerTheme.TEXT_PRIMARY);
            add(metaLabel);
            add(Box.createVerticalStrut(2));
            add(bodyLabel);
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends ActivityEntry> list,
                ActivityEntry value,
                int index,
                boolean isSelected,
                boolean cellHasFocus) {
            setBackground(isSelected ? new Color(30, 42, 64) : PokerTheme.BG_ELEVATED);
            metaLabel.setForeground(categoryColor(value.category()));
            metaLabel.setText(value.formattedTime() + "  •  " + value.title());
            bodyLabel.setText("<html><body style='width:240px;'>" + escapeHtml(value.message()) + "</body></html>");
            return this;
        }

        private static Color categoryColor(ActivityEntry.Category cat) {
            return switch (cat) {
                case LOBBY -> PokerTheme.SAPPHIRE;
                case TURN -> PokerTheme.GOLD_LIGHT;
                case MOVE -> PokerTheme.EMERALD;
                case DRAW -> PokerTheme.CYAN_GLOW;
                case SHOWDOWN -> PokerTheme.AMBER;
                case END -> PokerTheme.GOLD;
                case ERROR -> new Color(252, 129, 145);
                case OUTGOING -> new Color(180, 152, 255);
                case INFO -> PokerTheme.TEXT_SECONDARY;
            };
        }

        private static String escapeHtml(String text) {
            return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        }
    }
}
