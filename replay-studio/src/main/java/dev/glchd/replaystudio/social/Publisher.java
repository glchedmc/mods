package dev.glchd.replaystudio.social;

/** A platform publisher. Implementations use official public APIs over java.net.http. */
public interface Publisher {
	interface Status {
		void update(String text, double progress);
	}

	String id();

	/** Posts the media and returns a link (or a short confirmation). Throws on failure. */
	String publish(Post post, Status status) throws Exception;

	/** Checks the saved credentials; returns a short description of the connected account. */
	String test() throws Exception;
}
