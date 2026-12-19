package com.mistsmp.mod.client.lore;

import com.mistsmp.mod.network.LoreBookPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads a lore book from Mist SMP's archive. One parchment page at a time, with the title on the first page
 * and page buttons underneath. The server sends the text each time a book is opened; nothing is kept after
 * the screen closes.
 *
 * Text rules: blank lines separate paragraphs, single line breaks are kept, long lines wrap, and ||marked||
 * text is obfuscated (the mist ate it).
 */
public class LoreBookScreen extends Screen {

    private static final int PAGE_W = 192;
    private static final int PAGE_H = 232;
    private static final int MARGIN = 16;
    private static final int BUTTON_GAP = 6;

    private static final int FRAME = 0xFF2A1638;
    private static final int PAPER = 0xFFEFE4C8;
    private static final int PAPER_SHADE = 0xFFE2D4B0;
    private static final int GOLD = 0xFFE0B040;
    private static final int INK = 0xFF3B2A1A;
    private static final int TITLE_INK = 0xFF5B3A7A;
    private static final int FAINT = 0xFF8A7A5A;

    private final LoreBookPayload book;
    private final List<List<FormattedCharSequence>> pages = new ArrayList<>();
    private List<FormattedCharSequence> titleLines = List.of();
    private int page;
    private int left;
    private int top;
    private Button prev;
    private Button next;

    public LoreBookScreen(LoreBookPayload book) {
        super(Component.literal(book.title()));
        this.book = book;
    }

    @Override
    protected void init() {
        left = (width - PAGE_W) / 2;
        top = Math.max(6, (height - PAGE_H - 20 - BUTTON_GAP) / 2);
        paginate();
        page = Math.max(0, Math.min(page, pages.size() - 1));

        int buttonY = top + PAGE_H + BUTTON_GAP;
        prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1))
                .bounds(left, buttonY, 20, 20).build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1))
                .bounds(left + PAGE_W - 20, buttonY, 20, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(left + PAGE_W / 2 - 40, buttonY, 80, 20).build());
        updateButtons();
    }

    private int lineHeight() {
        return font.lineHeight + 1;
    }

    private void paginate() {
        pages.clear();
        int textWidth = PAGE_W - 2 * MARGIN;
        int perPage = (PAGE_H - 2 * MARGIN - lineHeight()) / lineHeight();   // last row is the page number

        titleLines = font.split(Component.literal(book.title()).withStyle(ChatFormatting.BOLD), textWidth);

        List<FormattedCharSequence> lines = new ArrayList<>();
        for (String paragraph : book.body().replace("\r", "").split("\n", -1)) {
            if (paragraph.isBlank()) {
                lines.add(FormattedCharSequence.EMPTY);
            } else {
                lines.addAll(font.split(withObscured(paragraph), textWidth));
            }
        }
        if (!book.footer().isBlank()) {
            lines.add(FormattedCharSequence.EMPTY);
            lines.addAll(font.split(Component.literal(book.footer()).withStyle(ChatFormatting.ITALIC), textWidth));
        }

        int index = 0;
        int capacity = Math.max(1, perPage - titleLines.size() - 1);   // the first page also holds the title
        do {
            if (!pages.isEmpty()) {
                while (index < lines.size() && lines.get(index) == FormattedCharSequence.EMPTY) index++;   // no blank top lines
            }
            int end = Math.min(lines.size(), index + capacity);
            pages.add(new ArrayList<>(lines.subList(index, end)));
            index = end;
            capacity = perPage;
        } while (index < lines.size());
    }

    /** Marks text the mist has eaten: ||like this|| is drawn obfuscated. */
    private static final String OBSCURE_MARK = "||";

    /**
     * One paragraph with ||marked|| parts in the obfuscated style. Markers pair up within the paragraph; an
     * unpaired one stays as typed. Matches the owner page preview (mist-ui utils/minecraftText.js).
     */
    static Component withObscured(String paragraph) {
        List<String> parts = new ArrayList<>(List.of(paragraph.split(java.util.regex.Pattern.quote(OBSCURE_MARK), -1)));
        if (parts.size() % 2 == 0) {
            String last = parts.remove(parts.size() - 1);
            parts.set(parts.size() - 1, parts.get(parts.size() - 1) + OBSCURE_MARK + last);
        }
        MutableComponent out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).isEmpty()) continue;
            MutableComponent piece = Component.literal(parts.get(i));
            out.append(i % 2 == 1 ? piece.withStyle(ChatFormatting.OBFUSCATED) : piece);
        }
        return out;
    }

    private void turn(int direction) {
        page = Math.max(0, Math.min(pages.size() - 1, page + direction));
        updateButtons();
    }

    private void updateButtons() {
        prev.active = page > 0;
        next.active = page < pages.size() - 1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);

        // Parchment with a dark frame and gold corners, matching the book's item art.
        graphics.fill(left - 3, top - 3, left + PAGE_W + 3, top + PAGE_H + 3, FRAME);
        graphics.fill(left, top, left + PAGE_W, top + PAGE_H, PAPER);
        graphics.fill(left + PAGE_W - 3, top, left + PAGE_W, top + PAGE_H, PAPER_SHADE);
        graphics.fill(left, top + PAGE_H - 3, left + PAGE_W, top + PAGE_H, PAPER_SHADE);
        corner(graphics, left - 3, top - 3);
        corner(graphics, left + PAGE_W - 2, top - 3);
        corner(graphics, left - 3, top + PAGE_H - 2);
        corner(graphics, left + PAGE_W - 2, top + PAGE_H - 2);

        int y = top + MARGIN;
        if (page == 0) {
            for (FormattedCharSequence line : titleLines) {
                graphics.text(font, line, left + (PAGE_W - font.width(line)) / 2, y, TITLE_INK, false);
                y += lineHeight();
            }
            y += lineHeight();
        }
        for (FormattedCharSequence line : pages.get(page)) {
            graphics.text(font, line, left + MARGIN, y, INK, false);
            y += lineHeight();
        }

        String number = (page + 1) + " / " + pages.size();
        graphics.text(font, number, left + (PAGE_W - font.width(number)) / 2, top + PAGE_H - MARGIN, FAINT, false);
    }

    private static void corner(GuiGraphicsExtractor graphics, int x, int y) {
        graphics.fill(x, y, x + 5, y + 5, GOLD);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}