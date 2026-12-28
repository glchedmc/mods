package dev.glchd.replaystudio.social;

/**
 * Base URLs for every platform API. Defaults are the official production endpoints; tests point them at a local mock
 * HttpServer. Nothing here uses private or undocumented APIs.
 */
public final class Endpoints {
	public static volatile String discord = "https://discord.com/api/v10";
	public static volatile String googleAuth = "https://accounts.google.com/o/oauth2/v2/auth";
	public static volatile String googleToken = "https://oauth2.googleapis.com/token";
	public static volatile String youtubeUpload = "https://www.googleapis.com/upload/youtube/v3";
	public static volatile String youtubeApi = "https://www.googleapis.com/youtube/v3";
	public static volatile String xAuth = "https://x.com/i/oauth2/authorize";
	public static volatile String xToken = "https://api.x.com/2/oauth2/token";
	public static volatile String xUpload = "https://upload.twitter.com/1.1/media/upload.json";
	public static volatile String xApi = "https://api.x.com/2";
	public static volatile String metaAuth = "https://www.facebook.com/v21.0/dialog/oauth";
	public static volatile String metaGraph = "https://graph.facebook.com/v21.0";
	public static volatile String instagramAuth = "https://www.instagram.com/oauth/authorize";
	public static volatile String instagramToken = "https://api.instagram.com/oauth/access_token";
	public static volatile String instagramGraph = "https://graph.instagram.com/v21.0";
	public static volatile String tiktokAuth = "https://www.tiktok.com/v2/auth/authorize/";
	public static volatile String tiktokApi = "https://open.tiktokapis.com";
	public static volatile String twitchAuth = "https://id.twitch.tv/oauth2/authorize";
	public static volatile String twitchToken = "https://id.twitch.tv/oauth2/token";
	public static volatile String twitchApi = "https://api.twitch.tv/helix";
	public static volatile String bluesky = "https://bsky.social";
	public static volatile String redditAuth = "https://www.reddit.com/api/v1/authorize";
	public static volatile String redditToken = "https://www.reddit.com/api/v1/access_token";
	public static volatile String redditApi = "https://oauth.reddit.com";
	public static volatile String imgur = "https://api.imgur.com/3";

	private Endpoints() {
	}
}
