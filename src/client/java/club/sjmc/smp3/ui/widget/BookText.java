package club.sjmc.smp3.ui.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import club.sjmc.smp3.notice.NoticePayloads;
import club.sjmc.smp3.ui.themes.PaperStyle;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

public final class BookText {
	public static final float TEXT_SCALE = .85F;
	private static final Pattern INLINE = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[([^]]+)]\\(([^)]+)\\)");
	private static final Pattern LIST = Pattern.compile("^([ \\t]*)-[ \\t]+");
	private static final Pattern NUMBERED = Pattern.compile("^([ \\t]*\\d+[.)、])[ \\t]+");
	private BookText() {}

	public static Layout layout(NoticePayloads.Body body, Font font, int width) {
		var result = new ArrayList<Line>();
		var plain = new StringBuilder();
		int top = 0;
		for (String line : body.text().split("\n", -1)) {
			float scale = TEXT_SCALE;
			MutableComponent text;
			if (!body.markdown()) {
				line = NUMBERED.matcher(line).replaceFirst("$1\u00A0");
				text = Component.literal(line);
			} else {
				boolean heading = line.matches("#{1,4} .*");
				if (heading) {
					scale *= switch (line.indexOf(' ')) {
						case 1 -> 1.75F;
						case 2 -> 1.5F;
						case 3 -> 1.25F;
						default -> 1.125F;
					};
					line = line.substring(line.indexOf(' ') + 1);
				} else {
					line = LIST.matcher(line).replaceFirst("$1•\u00A0");
					line = NUMBERED.matcher(line).replaceFirst("$1\u00A0");
				}
				text = inline(line);
				if (heading)
					text.withStyle(style -> style.withBold(true).withColor(0x6B4326));
			}
			int height = (int)Math.ceil(14 * scale);
			String paragraph = text.getString();
			if (!result.isEmpty())
				plain.append('\n');
			int paragraphStart = plain.length(), offset = 0;
			plain.append(paragraph.replace('\u00A0', ' '));
			var wrapped =
			    line.isEmpty() ? List.of(FormattedText.EMPTY) : font.splitIgnoringLanguage(text, (int)(width / scale));
			for (var part : wrapped) {
				String value = part.getString();
				offset = paragraph.indexOf(value, offset);
				var visual = Language.getInstance().getVisualOrder(part);
				float[] positions = new float[value.codePointCount(0, value.length()) + 1];
				int[] glyph = {0};
				visual.accept((index, style, codePoint) -> {
					int i = glyph[0]++;
					positions[i + 1] = positions[i] + font.getSplitter().stringWidth(
					                                      FormattedCharSequence.codepoint(codePoint, style));
					return true;
				});
				result.add(new Line(visual, top, scale, paragraphStart + offset, value, positions));
				offset += value.length();
				top += height;
			}
		}
		return new Layout(List.copyOf(result), top, plain.toString());
	}

	public record Line(FormattedCharSequence text, int top, float scale, int start, String value, float[] positions) {
		int indexAt(double x) {
			int glyph = 0;
			while (glyph + 1 < positions.length && x / scale >= (positions[glyph] + positions[glyph + 1]) / 2)
				glyph++;
			return start + value.offsetByCodePoints(0, glyph);
		}

		int xAt(int offset) {
			return Math.round(positions[value.codePointCount(0, Math.clamp(offset - start, 0, value.length()))]);
		}
	}

	public record Layout(List<Line> lines, int height, String plainText) {
		public static final Layout EMPTY = new Layout(List.of(), 0, "");

		public void render(GuiGraphicsExtractor graphics, Font font, int left, int top, int bottom, int scroll) {
			render(graphics, font, left, top, bottom, scroll, 0, 0);
		}

		private int lineAt(double y) {
			int low = 0, high = lines.size();
			while (low < high) {
				int mid = (low + high) >>> 1;
				if (lines.get(mid).top() <= y)
					low = mid + 1;
				else
					high = mid;
			}
			return Math.max(0, low - 1);
		}

		public int indexAt(double x, double y) {
			if (lines.isEmpty() || y < 0)
				return 0;
			if (y >= height)
				return plainText.length();
			return lines.get(lineAt(y)).indexAt(x);
		}

		public void render(GuiGraphicsExtractor graphics, Font font, int left, int top, int bottom, int scroll,
		                   int anchor, int caret) {
			int start = Math.min(anchor, caret), end = Math.max(anchor, caret);
			for (int i = lineAt(scroll); i < lines.size(); i++) {
				var line = lines.get(i);
				int y = top + line.top() - scroll;
				if (y >= bottom)
					break;
				graphics.pose().pushMatrix();
				graphics.pose().translate(left, y);
				graphics.pose().scale(line.scale(), line.scale());
				if (start < end && start < line.start() + line.value().length() && end > line.start())
					graphics.fill(line.xAt(start), -1, line.xAt(end), font.lineHeight + 1, 0x667F9DB3);
				graphics.text(font, line.text(), 0, 0, PaperStyle.INK, false);
				graphics.pose().popMatrix();
			}
		}
	}

	private static MutableComponent inline(String line) {
		MutableComponent text = Component.empty();
		var matcher = INLINE.matcher(line);
		int end = 0;
		while (matcher.find()) {
			text.append(line.substring(end, matcher.start()));
			if (matcher.group(1) != null)
				text.append(Component.literal(matcher.group(1)).withStyle(style -> style.withBold(true)));
			else if (matcher.group(2) != null)
				text.append(Component.literal(matcher.group(2)).withStyle(style -> style.withColor(0x78522E)));
			else
				text.append(matcher.group(3) + " (" + matcher.group(4) + ")");
			end = matcher.end();
		}
		return text.append(line.substring(end));
	}
}
