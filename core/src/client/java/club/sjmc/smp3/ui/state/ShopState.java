package club.sjmc.smp3.ui.state;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.menu.MenuPayloads;
import club.sjmc.smp3.shop.ShopPayloads;
import club.sjmc.smp3.shop.ShopService;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class ShopState {
	public final Map<String, ShopPayloads.Node> nodes = new LinkedHashMap<>();
	public final Map<String, List<ShopPayloads.Node>> children = new LinkedHashMap<>();
	public final Map<String, ShopPayloads.Entry> entries = new LinkedHashMap<>();
	private final StringBuilder incoming = new StringBuilder();
	private long incomingSession, closedSession, loadingSince;
	private int part, total;
	public long session, version;
	public String selected = "", message = "", catalogError = "";
	public ShopService.Quote quote;
	public boolean pending, pendingOpen;
	private final List<Listener> listeners = new CopyOnWriteArrayList<>();

	public interface Listener {
		default void shopCatalogChanged() {}

		default void shopQuoteChanged() {}
	}

	public void addListener(Listener listener) {
		listeners.remove(listener);
		listeners.add(listener);
	}

	public void removeListener(Listener listener) { listeners.remove(listener); }

	private void notifyShopCatalogChanged() { listeners.forEach(Listener::shopCatalogChanged); }

	private void notifyShopQuoteChanged() { listeners.forEach(Listener::shopQuoteChanged); }

	public void beginCatalog() {
		loadingSince = System.nanoTime();
		catalogError = "";
	}

	public void requestCatalog() {
		beginCatalog();
		if (ClientPlayNetworking.canSend(MenuPayloads.Request.TYPE))
			ClientPlayNetworking.send(MenuPayloads.Request.INSTANCE);
		else
			catalogError = "连接不可用，请重新进入服务器";
	}

	public String catalogStatus() {
		if (catalogError.isEmpty() && loadingSince != 0 && System.nanoTime() - loadingSince >= 10_000_000_000L)
			catalogError = "商品加载超时";
		return !catalogError.isEmpty() ? catalogError : loadingSince != 0 || session == 0 ? "正在加载商品…" : "";
	}

	public void retryCatalog() {
		if (catalogError.isEmpty())
			return;
		close();
		requestCatalog();
		notifyShopCatalogChanged();
	}

	public void accept(ShopPayloads.Catalog payload) {
		if (payload.session() <= closedSession)
			return;
		if (payload.total() < 1 || payload.total() > ShopPayloads.MAX_PARTS) {
			catalogFailed(payload, new IllegalArgumentException("Invalid catalog part count"));
			return;
		}
		if (payload.part() == 0) {
			beginCatalog();
			incoming.setLength(0);
			incomingSession = payload.session();
			part = 0;
			total = payload.total();
		}
		if (payload.session() != incomingSession || payload.part() != part || payload.total() != total) {
			catalogFailed(payload, new IllegalArgumentException("Unexpected catalog part"));
			return;
		}
		incoming.append(payload.text());
		if (++part != total)
			return;
		ShopPayloads.View view;
		try {
			view = ShopPayloads.JSON.fromJson(incoming.toString(), ShopPayloads.View.class);
		} catch (RuntimeException error) {
			catalogFailed(payload, error);
			return;
		}
		incoming.setLength(0);
		if (view == null || view.nodes() == null) {
			catalogFailed(payload, new IllegalArgumentException("Missing catalog nodes"));
			return;
		}
		nodes.clear();
		children.clear();
		entries.clear();
		for (var node : view.nodes()) {
			nodes.put(node.id(), node);
			children.computeIfAbsent(node.parent(), _ -> new ArrayList<>()).add(node);
			for (var entry : node.entries())
				entries.put(entry.id(), entry);
		}
		catalogError = "";
		loadingSince = 0;
		session = payload.session();
		version = 0;
		quote = null;
		pending = false;
		message = "";
		if (!entries.containsKey(selected))
			selected = "";
		pendingOpen = payload.open();
		notifyShopCatalogChanged();
	}
	private void catalogFailed(ShopPayloads.Catalog payload, RuntimeException error) {
		incoming.setLength(0);
		catalogError = "商品加载失败";
		Smp3Core.LOGGER.warn("Shop catalog failed: session={} part={}/{} expected={}", payload.session(),
		                     payload.part(), payload.total(), part, error);
	}

	public void accept(ShopPayloads.State payload) {
		if (payload.session() != session || !payload.entry().equals(selected) || payload.version() <= version)
			return;
		version = payload.version();
		quote = payload.quote();
		message = payload.message();
		pending = false;
		notifyShopQuoteChanged();
	}
	public void select(String id) {
		selected = id;
		quote = null;
		pending = true;
		message = "";
		request(ShopPayloads.Action.SELECT, 0);
	}
	public void trade(int batches) {
		if (pending || quote == null || batches < 1 || batches > quote.maximum())
			return;
		pending = true;
		message = "正在交易…";
		request(ShopPayloads.Action.TRADE, batches);
	}
	private void request(ShopPayloads.Action action, int batches) {
		ClientPlayNetworking.send(new ShopPayloads.Request(session, action, selected, version, batches));
	}
	public void close() {
		long closing = Math.max(session, incomingSession);
		if (ClientPlayNetworking.canSend(ShopPayloads.Request.TYPE))
			ClientPlayNetworking.send(new ShopPayloads.Request(closing, ShopPayloads.Action.CLOSE, "", 0, 0));
		clear();
		closedSession = closing;
	}
	public void clear() {
		nodes.clear();
		children.clear();
		entries.clear();
		incoming.setLength(0);
		session = version = incomingSession = closedSession = loadingSince = 0;
		part = total = 0;
		selected = message = catalogError = "";
		quote = null;
		pending = pendingOpen = false;
	}
}
