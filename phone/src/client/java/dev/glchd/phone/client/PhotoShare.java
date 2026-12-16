package dev.glchd.phone.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.glchd.phone.PhoneMod;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.zip.Deflater;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * Sending photos to a friend over the hidden whisper channel. A photo is shrunk, saved as a small JPEG, deflated and
 * base64url encoded, then split into pieces (one whisper each). Pieces go out through the normal PhoneNet queue, so the
 * 1.5 s / 24-per-minute throttle applies and servers are not spammed. Friends only.
 */
public final class PhotoShare {
	static final int CHUNK = 170;
	static final int MAX_BYTES = 48 * 1024;
	static final int MAX_PIECES = 90;

	private static final class Job {
		String to;
		String id;
		String[] parts;
		int next;
		String gid = "";
		java.util.List<String> rcpts = new java.util.ArrayList<>();
		int ri;
		boolean anyOk;
		PhoneData.@Nullable Msg msg;
	}

	private static final ArrayDeque<Job> JOBS = new ArrayDeque<>();
	private static int seq;

	private static final class Incoming {
		String[] parts;
		int got;
		long at;
	}

	private static final Map<String, Incoming> IN = new HashMap<>();

	/** Progress text for the thread ("Sending photo 3/20"), or "" */
	public static String status = "";
	/** "Photo sent" toast */
	public static long sentToastAt;
	public static long recvToastAt;
	public static String recvToastFrom = "";

	private PhotoShare() {
	}

	static Path receivedDir() {
		return Photos.dir().resolve("received");
	}

	/** File of a photo message. */
	public static @Nullable Path fileOf(PhoneData.Msg m, String peer) {
		if (m.img == null || m.img.isEmpty()) {
			return null;
		}
		Path p = m.img.startsWith("r/") ? receivedDir().resolve(m.img.substring(2)) : Photos.dir().resolve(m.img);
		return Files.isRegularFile(p) ? p : null;
	}

	/** Queue a photo file for a friend. Returns an error message, or null when queued. */
	public static @Nullable String send(String to, Path file) {
		return sendTo(to, file, "");
	}

	/** Queue a photo for every member of a group chat. */
	public static @Nullable String sendGroup(String gid, Path file) {
		return sendTo(Social.convKey(gid), file, gid);
	}

	private static @Nullable String sendTo(String to, Path file, String gid) {
		java.util.List<String> rc = new java.util.ArrayList<>();
		if (gid.isEmpty()) {
			if (!PhoneNet.online(to)) {
				return to + " is not online here";
			}
			rc.add(to);
		} else {
			PhoneData.Group g = PhoneData.get().groups.get(gid);
			if (g != null) {
				for (String m : g.members) {
					if (!m.equalsIgnoreCase(PhoneNet.me()) && PhoneData.get().isFriend(m) && PhoneNet.online(m)) {
						rc.add(m);
					}
				}
			}
			if (rc.isEmpty()) {
				return "No group member is online here";
			}
		}
		if (JOBS.size() >= 3) {
			return "Still sending the last photo";
		}
		try {
			byte[] data = encode(file);
			if (data == null) {
				return "Could not read that photo";
			}
			String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(data);
			int n = (b64.length() + CHUNK - 1) / CHUNK;
			if (n > MAX_PIECES) {
				return "That photo is too big to send";
			}
			Job j = new Job();
			j.to = to;
			j.gid = gid;
			j.rcpts = rc;
			j.id = Integer.toString((int) (System.currentTimeMillis() / 1000 % 46656) * 36 + (++seq % 36), 36);
			j.parts = new String[n];
			for (int i = 0; i < n; i++) {
				j.parts[i] = b64.substring(i * CHUNK, Math.min(b64.length(), (i + 1) * CHUNK));
			}
			j.msg = PhoneData.get().addPhoto(to, Photos.dir().relativize(file).toString().replace('\\', '/'), true, true);
			j.msg.ok = true;
			JOBS.add(j);
			status = "Sending photo...";
			PhoneData.get().touch();
			Photos.dirty = true;
			return null;
		} catch (Exception e) {
			PhoneMod.LOGGER.warn("Phone could not prepare the photo", e);
			return "Could not send that photo";
		}
	}

	public static boolean busy() {
		return !JOBS.isEmpty();
	}

	/** Called every client tick. */
	public static void tick() {
		long now = System.currentTimeMillis();
		Job j = JOBS.peek();
		if (j != null && PhoneNet.queued() == 0) {
			while (j.ri < j.rcpts.size() && !PhoneNet.online(j.rcpts.get(j.ri))) {
				j.ri++;
				j.next = 0;
			}
			if (j.ri >= j.rcpts.size()) {
				if (j.msg != null && !j.anyOk) {
					j.msg.ok = false;
				}
				JOBS.poll();
				status = "";
				if (j.anyOk) {
					sentToastAt = now;
				}
			} else if (false) {
			} else {
				String rcpt = j.rcpts.get(j.ri);
				String body = j.id + "." + j.next + "." + j.parts.length + "." + j.parts[j.next];
				boolean sent = j.gid.isEmpty() ? PhoneNet.sendPhoto(rcpt, body) : PhoneNet.sendGroupPhoto(rcpt, j.gid + "." + body);
				if (sent) {
					j.anyOk = true;
					j.next++;
					int done = j.ri * j.parts.length + j.next, all = j.rcpts.size() * j.parts.length;
					status = "Sending photo " + done + "/" + all;
					if (j.next >= j.parts.length) {
						j.next = 0;
						j.ri++;
					}
					if (j.ri >= j.rcpts.size()) {
						JOBS.poll();
						status = "";
						sentToastAt = now;
					}
				}
			}
		}
		for (Iterator<Map.Entry<String, Incoming>> it = IN.entrySet().iterator(); it.hasNext();) {
			if (now - it.next().getValue().at > 180_000) {
				it.remove();
			}
		}
	}

	/** One received piece: id.index.total.data */
	static void receive(String from, String body, String gid) {
		String[] p = body.split("\\.", 4);
		if (p.length < 4 || !p[0].matches("[a-z0-9]{1,8}")) {
			return;
		}
		int idx, total;
		try {
			idx = Integer.parseInt(p[1]);
			total = Integer.parseInt(p[2]);
		} catch (NumberFormatException e) {
			return;
		}
		if (total < 1 || total > MAX_PIECES || idx < 0 || idx >= total || !p[3].matches("[A-Za-z0-9_-]*")) {
			return;
		}
		String key = PhoneData.key(from) + "/" + p[0];
		Incoming in = IN.get(key);
		if (in == null || in.parts.length != total) {
			if (IN.size() > 8) {
				IN.clear();
			}
			in = new Incoming();
			in.parts = new String[total];
			IN.put(key, in);
		}
		in.at = System.currentTimeMillis();
		if (in.parts[idx] == null) {
			in.parts[idx] = p[3];
			in.got++;
		}
		if (in.got < total) {
			return;
		}
		IN.remove(key);
		StringBuilder b = new StringBuilder();
		for (String s : in.parts) {
			b.append(s);
		}
		try {
			byte[] data = Base64.getUrlDecoder().decode(b.toString());
			if (data.length > MAX_BYTES * 2) {
				return;
			}
			BufferedImage bi = ImageIO.read(new ByteArrayInputStream(data));
			if (bi == null || bi.getWidth() > 1024 || bi.getHeight() > 1024) {
				return;
			}
			NativeImage img = new NativeImage(bi.getWidth(), bi.getHeight(), false);
			for (int y = 0; y < bi.getHeight(); y++) {
				for (int x = 0; x < bi.getWidth(); x++) {
					img.setPixel(x, y, bi.getRGB(x, y));
				}
			}
			Files.createDirectories(receivedDir());
			String name = "from_" + PhoneData.key(from).replaceAll("[^a-z0-9_]", "") + "_"
				+ LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")) + "_" + p[0] + ".png";
			img.writeToFile(receivedDir().resolve(name));
			img.close();
			String conv = gid.isEmpty() ? from : Social.convKey(gid);
			PhoneData.get().addPhoto(conv, "r/" + name, false, true);
			if (!gid.isEmpty()) {
				PhoneData.Conv gc = PhoneData.get().conv(conv);
				gc.msgs.get(gc.msgs.size() - 1).from = from;
			}
			PhoneScreen.onMessage(conv);
			PhoneScreen.onPhotoReceived(from);
			Photos.dirty = true;
			if (gid.isEmpty()) {
				PhoneNet.sendSignal(from, "dl", "");
			}
			recvToastAt = System.currentTimeMillis();
			recvToastFrom = from;
			PhoneNet.notify(net.minecraft.network.chat.Component.literal("Messages"), net.minecraft.network.chat.Component.literal(from + ": Photo"), 1.4f);
		} catch (Exception e) {
			PhoneMod.LOGGER.warn("Phone could not read a received photo", e);
		}
	}

	/** Shrink to at most 240 px on the long side and write a JPEG, lowering quality until it fits. */
	private static byte @Nullable [] encode(Path file) throws Exception {
		BufferedImage src;
		try (InputStream is = Files.newInputStream(file)) {
			src = ImageIO.read(is);
		}
		if (src == null) {
			return null;
		}
		int maxSide = 240;
		for (float q = 0.7f; maxSide >= 96; q -= 0.15f) {
			double k = Math.min(1.0, maxSide / (double) Math.max(src.getWidth(), src.getHeight()));
			int w = Math.max(1, (int) Math.round(src.getWidth() * k)), h = Math.max(1, (int) Math.round(src.getHeight() * k));
			BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			java.awt.Graphics2D g2 = dst.createGraphics();
			g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g2.drawImage(src, 0, 0, w, h, null);
			g2.dispose();
			byte[] jpg = jpeg(dst, Math.max(0.3f, q));
			if (jpg.length <= MAX_BYTES && (jpg.length * 4 / 3 / CHUNK) < MAX_PIECES) {
				return jpg;
			}
			if (q < 0.4f) {
				maxSide = maxSide * 3 / 4;
				q = 0.75f;
			}
		}
		return null;
	}

	private static byte[] jpeg(BufferedImage img, float q) throws Exception {
		ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
			w.setOutput(ios);
			ImageWriteParam prm = w.getDefaultWriteParam();
			prm.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			prm.setCompressionQuality(q);
			w.write(null, new IIOImage(img, null, null), prm);
		} finally {
			w.dispose();
		}
		return bos.toByteArray();
	}

	@SuppressWarnings("unused")
	private static final Class<?> KEEP = Deflater.class;
	@SuppressWarnings("unused")
	private static final Minecraft KEEP2 = null;
}
