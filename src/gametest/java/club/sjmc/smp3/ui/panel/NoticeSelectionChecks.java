package club.sjmc.smp3.ui.panel;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import club.sjmc.smp3.notice.NoticeCatalog;
import club.sjmc.smp3.notice.NoticePayloads;
import club.sjmc.smp3.ui.state.ServerBookState;
import club.sjmc.smp3.ui.widget.BookText;
import club.sjmc.smp3.ui.widget.PanelContext;
import club.sjmc.smp3.ui.widget.Rect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

public final class NoticeSelectionChecks {
	public static void run() {
		var client = Minecraft.getInstance();
		String url = "https://example.com/"
		             + "abcdef".repeat(80);
		String source = "# 标题\n中文 **加粗** English 😀\n\n[网址](" + url + ")\n";
		String expected = "标题\n中文 加粗 English 😀\n\n网址 (" + url + ")\n";
		var body = new NoticePayloads.Body("selection", "1", source, true);
		for (int width : new int[] {60, 350}) {
			var layout = BookText.layout(body, client.font, width);
			if (!layout.plainText().equals(expected))
				throw new AssertionError("Copy text changed spaces, paragraphs or a wrapped URL");
			for (var line : layout.lines()) {
				if (layout.indexAt(-1, line.top()) != line.start() ||
				    layout.indexAt(10000, line.top()) != line.start() + line.value().length())
					throw new AssertionError("Selection boundaries did not match a wrapped line");
			}
		}
		var state = new ServerBookState();
		state.messages = List.of(new NoticeCatalog.Entry("selection", "all", "Selection", "", "1", 8));
		state.bodies.put(body.id(), body);
		var panel = new NoticePanel(state);
		String clipboard = client.keyboardHandler.getClipboard();
		var copy = new KeyEvent(InputConstants.KEY_C, 'c', InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER);
		var all = new KeyEvent(InputConstants.KEY_A, 'a', InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER);
		var mouse = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
		try {
			panel.layout(new Rect(0, 0, 600, 200), new PanelContext(0, 0));
			var start = new MouseButtonEvent(208, 56, mouse);
			float selectedWidth = client.font.width(Component.literal("中文 ").append(
			                          Component.literal("加粗").withStyle(style -> style.withBold(true)))) *
			                      BookText.TEXT_SCALE;
			var end = new MouseButtonEvent(208 + selectedWidth, 56, mouse);
			for (boolean backwards : new boolean[] {false, true}) {
				panel.mouseClicked(backwards ? end : start, false);
				panel.mouseDragged(backwards ? start : end, 0, 0);
				panel.mouseReleased(backwards ? start : end);
				panel.keyPressed(copy);
				if (!client.keyboardHandler.getClipboard().equals("中文 加粗"))
					throw new AssertionError("Mouse selection did not account for heading height, bold text or scale");
			}
			panel.keyPressed(all);
			panel.layout(new Rect(0, 0, 450, 200), new PanelContext(0, 0));
			panel.mouseScrolled(210, 60, 0, -2);
			if (!panel.mouseClicked(new MouseButtonEvent(419, 80, mouse), false) ||
			    !panel.mouseDragged(new MouseButtonEvent(419, 140, mouse), 0, 60) ||
			    !panel.mouseReleased(new MouseButtonEvent(419, 140, mouse)))
				throw new AssertionError("Text selection intercepted the scrollbar");
			panel.keyPressed(copy);
			if (!client.keyboardHandler.getClipboard().equals(expected))
				throw new AssertionError("Select-all changed after scrolling or resizing");
			state.bodies.put(body.id(), new NoticePayloads.Body(body.id(), "1", "更新正文", false));
			panel.noticeBodyChanged();
			client.keyboardHandler.setClipboard("unchanged");
			panel.keyPressed(copy);
			if (!client.keyboardHandler.getClipboard().equals("unchanged"))
				throw new AssertionError("Body update retained a stale selection or empty copy cleared the clipboard");
		} finally {
			panel.close();
			client.keyboardHandler.setClipboard(clipboard);
		}
	}
}
