package com.fongmi.android.tv.music;

import com.google.gson.JsonObject;

import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
* 升级版67 第 3 条：kw 酷我 + kg 酷狗浏览线（歌单广场/排行榜/榜内歌曲/歌单详情/歌单搜索）
* 对真实响应固件的验证。固件是 2026-11-07 沙箱活测时从两家官方接口原样抓回的真实响应：
* 条数可裁（kw 详情 musiclist 裁至 5、榜内歌曲裁至 5、kg 榜单 info 裁至 8、榜内歌曲裁至 5、
* kg 详情 HTML 只保留 global/global.data/简介三处原文片段且歌曲裁至 3），字段一字未改；
* kw wbd 的密文固件因密文不可裁，是把裁后的真实条目 JSON 按同一 wbd 算法（同密钥同模式）
* 重新加密的产物，条目本身仍是活测原样。所有条数断言一律等值——66 版只查非空放行过截断
* 事故，本批不许重犯。锁的命门：kw songmid 与 N_MINFO/n_minfo 音质、kg audio_id/hash 与
* 每档独立 hash、复合 id（kw digest-8__、kg id_）的拼装口径。
*/
public class LxBrowseKwKg67Test {

private static final String SEAT = "lx:test.js";

private static String resource(String name) throws Exception {
try (InputStream in = LxBrowseKwKg67Test.class.getResourceAsStream("/" + name)) {
assertNotNull("missing test resource " + name, in);
return new String(in.readAllBytes(), StandardCharsets.UTF_8);
}
}

private static void assertKgTypes(MusicSong song) {
JsonObject extras = song.getExtras();
assertFalse(extras.get("songmid").getAsString().isEmpty());
assertFalse(extras.get("hash").getAsString().isEmpty());
JsonObject typeMap = extras.getAsJsonObject("_types");
for (String type: song.getQualities()) {
assertTrue("missing per-quality hash for " + type,
typeMap.has(type) && typeMap.getAsJsonObject(type).has("hash")
&&!typeMap.getAsJsonObject(type).get("hash").getAsString().isEmpty());
}
}

// ---------------- kw 歌单广场 ----------------

@Test
public void kwPlaylistsNewParses() throws Exception {
LxBrowse.PlaylistPage page = LxKwBrowse.parsePlaylists(resource("lx-browse-kw-playlists-new.json"), 1);
assertEquals(36, page.cards.size());
assertEquals(9084, page.total);
assertTrue(page.hasMore);
LxBrowse.PlaylistCard first = page.cards.get(0);
assertEquals("kw", first.platform);
assertEquals("digest-8__3678980289", first.id);
assertEquals("冬情雪意：拉满氛围 恋爱瘾突袭", first.name);
assertEquals("统文", first.author);
assertEquals("3088", first.playCount);
assertEquals(61, first.total);
assertTrue(first.img.startsWith("http"));
}

@Test
public void kwPlaylistsHotParses() throws Exception {
LxBrowse.PlaylistPage page = LxKwBrowse.parsePlaylists(resource("lx-browse-kw-playlists-hot.json"), 1);
assertEquals(36, page.cards.size());
assertEquals(1754, page.total);
LxBrowse.PlaylistCard first = page.cards.get(0);
assertEquals("digest-8__3678617986", first.id);
assertEquals("古风戏腔丨一曲舞霓裳清影醉红颜", first.name);
assertEquals("88万", first.playCount);
assertEquals(104, first.total);
}

@Test
public void kwPlaylistsRequestOrderByKind() {
assertTrue(LxKwBrowse.buildPlaylistsRequest(LxBrowse.KIND_RECOMMEND, 1).url.contains("order=new"));
assertTrue(LxKwBrowse.buildPlaylistsRequest(LxBrowse.KIND_HOT, 2).url.contains("order=hot"));
assertTrue(LxKwBrowse.buildPlaylistsRequest(LxBrowse.KIND_HOT, 2).url.contains("pn=2"));
}

// ---------------- kw 排行榜 ----------------

@Test
public void kwBoardsDynamicKeepsPic() throws Exception {
List<LxBrowse.BoardCard> boards = LxKwBrowse.parseBoards(resource("lx-browse-kw-boards.json"));
assertEquals(31, boards.size());
LxBrowse.BoardCard first = boards.get(0);
assertEquals("340", first.id);
assertEquals("青少年专属飙升榜", first.name);
assertTrue(first.img.startsWith("http"));
boolean foundHot = false;
for (LxBrowse.BoardCard board: boards) {
if ("93".equals(board.id)) {
foundHot = true;
assertEquals("酷我飙升榜", board.name);
}
}
assertTrue(foundHot);
}

@Test
public void kwBoardsFallbackHardcoded() throws Exception {
List<LxBrowse.BoardCard> boards = LxKwBrowse.hardcodedBoards();
assertEquals(43, boards.size());
assertEquals("93", boards.get(0).id);
assertEquals("飙升榜", boards.get(0).name);
assertEquals("", boards.get(0).img);
assertEquals("151", boards.get(42).id);
// 动态路失败时 boards() 必须回退硬编码而不是抛错或给空。
List<LxBrowse.BoardCard> viaFetcher = LxKwBrowse.boards(req -> {
throw new Exception("offline");
});
assertEquals(43, viaFetcher.size());
}

@Test
public void kwBoardSongsJsonParses() throws Exception {
LxSinger.SongPage page = LxKwBrowse.parseBoardSongsJson(resource("lx-browse-kw-board-songs.json"), 1, SEAT);
assertEquals(300, page.total);
assertEquals(5, page.songs.size());
assertTrue(page.hasMore);
MusicSong first = page.songs.get(0);
assertEquals("kw", first.getPlatform());
assertEquals("651621673", first.getExtras().get("songmid").getAsString());
assertEquals("无奈的思绪", first.getTitle());
assertEquals("嘉慧", first.getArtist());
assertEquals("无奈的思绪", first.getAlbum());
assertEquals("103342892", first.getExtras().get("albumId").getAsString());
assertTrue(first.getArtwork().startsWith("http"));
assertEquals(156000, first.getDurationMs());
assertEquals(3, first.getQualities().size());
assertTrue(first.getQualities().contains("flac"));
assertTrue(first.getQualities().contains("320k"));
assertTrue(first.getQualities().contains("128k"));
}

@Test
public void kwBoardSongsWbdDecrypts() throws Exception {
LxSinger.SongPage page = LxKwBrowse.parseBoardSongs(resource("lx-browse-kw-board-songs.txt"), 1, SEAT);
assertEquals(300, page.total);
assertEquals(5, page.songs.size());
assertEquals("651621673", page.songs.get(0).getExtras().get("songmid").getAsString());
assertEquals("无奈的思绪", page.songs.get(0).getTitle());
}

@Test
public void kwBoardSongsRequestShape() throws Exception {
LxSearch.Req req = LxKwBrowse.buildBoardSongsRequest("16", 1);
assertTrue(req.url.startsWith("https://wbd.kuwo.cn/api/bd/bang/bang_info?data="));
assertTrue(req.url.contains("&appId=y67sprxhhpws&sign="));
String sign = req.url.substring(req.url.lastIndexOf("sign=") + 5);
assertTrue(sign.matches("[0-9A-F]{32}"));
}

// ---------------- kw 歌单详情 ----------------

@Test
public void kwPlaylistDetailParses() throws Exception {
LxBrowse.Detail detail = LxKwBrowse.parsePlaylistDetail(resource("lx-browse-kw-detail.json"), 1, SEAT);
assertEquals("古风戏腔丨一曲舞霓裳清影醉红颜", detail.name);
assertEquals("kw2427722717", detail.author);
assertEquals("88万", detail.playCount);
assertTrue(detail.desc.startsWith("台上解语花"));
assertTrue(detail.img.startsWith("http"));
assertEquals(104, detail.total);
assertEquals(5, detail.songs.size());
assertFalse(detail.hasMore);
MusicSong first = detail.songs.get(0);
assertEquals("6304356", first.getExtras().get("songmid").getAsString());
assertEquals("牵丝戏", first.getTitle());
assertEquals("银临、Aki阿杰", first.getArtist());
assertEquals("牵丝戏", first.getAlbum());
assertEquals(239000, first.getDurationMs());
assertEquals(3, first.getQualities().size());
assertTrue(first.getQualities().contains("flac"));
}

@Test
public void kwPlaylistDetailDispatchDigest8() throws Exception {
List<String> urls = new ArrayList<>();
LxBrowseSearch.Fetcher fetcher = req -> {
urls.add(req.url);
return resource("lx-browse-kw-detail.json");
};
LxBrowse.Detail detail = LxKwBrowse.playlistDetail(fetcher, "digest-8__3678617986", 1, SEAT);
assertEquals(1, urls.size());
assertTrue(urls.get(0).contains("pid=3678617986"));
assertEquals(5, detail.songs.size());
// 纯数字 id 同样按 digest 8 主路径。
urls.clear();
LxKwBrowse.playlistDetail(fetcher, "3678617986", 1, SEAT);
assertEquals(1, urls.size());
assertTrue(urls.get(0).contains("pid=3678617986"));
}

@Test
public void kwPlaylistDetailDigest13ReturnsEmpty() throws Exception {
LxBrowse.Detail detail = LxKwBrowse.playlistDetail(req -> {
fail("digest13 must not hit network");
return "";
}, "digest-13__123456", 1, SEAT);
assertEquals(0, detail.total);
assertTrue(detail.songs.isEmpty());
}

@Test
public void kwPlaylistDetailDigest5TwoSteps() throws Exception {
List<String> urls = new ArrayList<>();
LxBrowseSearch.Fetcher fetcher = req -> {
urls.add(req.url);
if (req.url.contains("qukudata")) return "{\"child\":[{\"sourceid\":\"3678617986\"}]}";
return resource("lx-browse-kw-detail.json");
};
LxBrowse.Detail detail = LxKwBrowse.playlistDetail(fetcher, "digest-5__555", 1, SEAT);
assertEquals(2, urls.size());
assertTrue(urls.get(0).contains("cont=ninfo"));
assertTrue(urls.get(0).contains("node=555"));
assertTrue(urls.get(1).contains("pid=3678617986"));
assertEquals(5, detail.songs.size());
// ninfo 对非 digest5 节点只回 {}（2026-11-07 活测原样），解析必须给空串而不是乱值。
assertEquals("", LxKwBrowse.parseDigest5SourceId("{}"));
assertEquals("3678617986", LxKwBrowse.parseDigest5SourceId("{\"child\":[{\"sourceid\":\"3678617986\"}]}"));
}

// ---------------- kw 歌单搜索 ----------------

@Test
public void kwSearchPlaylistsParses() throws Exception {
LxBrowse.PlaylistPage page = LxKwBrowse.parseSearchPlaylists(resource("lx-browse-kw-search.txt"), 1);
assertEquals(142, page.total);
assertEquals(20, page.cards.size());
assertTrue(page.hasMore);
LxBrowse.PlaylistCard first = page.cards.get(0);
assertEquals("2867496601", first.id);
assertEquals("终于等到周杰伦，说好不哭你今天哭了吗？", first.name);
assertEquals("第一天", first.author);
assertEquals("567万", first.playCount);
assertEquals(177, first.total);
assertTrue(first.img.startsWith("http"));
}

// ---------------- kg 歌单广场 ----------------

@Test
public void kgPlaylistsRecommendParses() throws Exception {
LxBrowse.PlaylistPage page = LxKgBrowse.parsePlaylists(resource("lx-browse-kg-special-t5.json"));
assertEquals(20, page.cards.size());
assertEquals(-1, page.total);
assertTrue(page.hasMore);
LxBrowse.PlaylistCard first = page.cards.get(0);
assertEquals("kg", first.platform);
assertEquals("id_3339907", first.id);
assertEquals("乡村之旅：安静惬意·与自然同在", first.name);
assertEquals("蔓若", first.author);
assertEquals("1719万", first.playCount);
// 广场响应 songcount 缺失、song_count 恒 0：歌曲数未知必须是 -1，不许拿 0 冒充。
assertEquals(-1, first.total);
}

@Test
public void kgPlaylistsHotParses() throws Exception {
LxBrowse.PlaylistPage page = LxKgBrowse.parsePlaylists(resource("lx-browse-kg-special-t6.json"));
assertEquals(20, page.cards.size());
LxBrowse.PlaylistCard first = page.cards.get(0);
assertEquals("id_636158", first.id);
assertEquals("抖音歌曲最火的歌【持续更新】", first.name);
assertEquals("429496.7万", first.playCount);
}

@Test
public void kgRecommendParses() throws Exception {
List<LxBrowse.PlaylistCard> cards = LxKgBrowse.parseRecommendPlaylists(resource("lx-browse-kg-recommend.json"));
assertEquals(6, cards.size());
LxBrowse.PlaylistCard first = cards.get(0);
assertEquals("id_4392752", first.id);
assertEquals("暖场小曲：深夜酒吧的走心时刻", first.name);
assertEquals("深夜一只猫", first.author);
assertEquals("273.1万", first.playCount);
assertTrue(first.img.startsWith("http"));
}

@Test
public void kgPlaylistsMergeRecommendFirstPageOnly() throws Exception {
LxBrowseSearch.Fetcher fetcher = req -> {
if (req.url.contains("guess_special_recommend")) return resource("lx-browse-kg-recommend.json");
return resource("lx-browse-kg-special-t5.json");
};
LxBrowse.PlaylistPage merged = LxKgBrowse.playlists(fetcher, LxBrowse.KIND_RECOMMEND, 1);
assertEquals(26, merged.cards.size());
assertEquals("id_4392752", merged.cards.get(0).id);
assertEquals("id_3339907", merged.cards.get(6).id);
assertTrue(merged.hasMore);
// 热门不触发推荐合并。
LxBrowse.PlaylistPage hot = LxKgBrowse.playlists(fetcher, LxBrowse.KIND_HOT, 1);
assertEquals(20, hot.cards.size());
// 推荐接口失败只跳过合并，广场结果照常。
LxBrowseSearch.Fetcher broken = req -> {
if (req.url.contains("guess_special_recommend")) throw new Exception("conn reset");
return resource("lx-browse-kg-special-t5.json");
};
LxBrowse.PlaylistPage fallback = LxKgBrowse.playlists(broken, LxBrowse.KIND_RECOMMEND, 1);
assertEquals(20, fallback.cards.size());
}

@Test
public void kgPlaylistsRequestShape() {
assertTrue(LxKgBrowse.buildPlaylistsRequest(LxBrowse.KIND_RECOMMEND, 1).url.contains("t=5"));
assertTrue(LxKgBrowse.buildPlaylistsRequest(LxBrowse.KIND_HOT, 1).url.contains("t=6"));
LxSearch.Req recommend = LxKgBrowse.buildRecommendRequest();
assertTrue(recommend.isPost());
assertEquals("KuGou2012-8275-web_browser_event_handler", recommend.headers.get("User-Agent"));
assertTrue(recommend.body.contains("f1f93580115bb106680d2375f8032d96"));
}

// ---------------- kg 排行榜 ----------------

@Test
public void kgBoardsDynamicParses() throws Exception {
List<LxBrowse.BoardCard> boards = LxKgBrowse.parseBoards(resource("lx-browse-kg-boards.json"));
assertEquals(8, boards.size());
LxBrowse.BoardCard first = boards.get(0);
assertEquals("8888", first.id);
assertEquals("TOP500", first.name);
assertFalse(first.img.contains("{size}"));
assertTrue(first.img.contains("240"));
}

@Test
public void kgBoardsFallbackHardcoded() throws Exception {
List<LxBrowse.BoardCard> boards = LxKgBrowse.hardcodedBoards();
assertEquals(51, boards.size());
assertEquals("8888", boards.get(0).id);
assertEquals("TOP500", boards.get(0).name);
assertEquals("33161", boards.get(50).id);
assertEquals("古风新歌榜", boards.get(50).name);
List<LxBrowse.BoardCard> viaFetcher = LxKgBrowse.boards(req -> {
throw new Exception("offline");
});
assertEquals(51, viaFetcher.size());
}

@Test
public void kgBoardSongsParse() throws Exception {
LxSinger.SongPage page = LxKgBrowse.parseBoardSongs(resource("lx-browse-kg-board-songs.json"), 1, SEAT);
assertEquals(500, page.total);
assertEquals(5, page.songs.size());
assertTrue(page.hasMore);
MusicSong first = page.songs.get(0);
assertEquals("kg", first.getPlatform());
assertEquals("656912730", first.getExtras().get("songmid").getAsString());
assertEquals("时过境迁", first.getTitle());
assertEquals("苏艺馨Chency", first.getArtist());
assertEquals(236000, first.getDurationMs());
assertEquals(4, first.getQualities().size());
assertKgTypes(first);
JsonObject typeMap = first.getExtras().getAsJsonObject("_types");
assertEquals("DB3014A58B305E63F94ECBE4AA8C9AE1", typeMap.getAsJsonObject("128k").get("hash").getAsString());
assertEquals("8648A05FEC5ABDA68759BE6782EE2F19", typeMap.getAsJsonObject("320k").get("hash").getAsString());
assertEquals("75D1927935025E56C31B0989412F1C9E", typeMap.getAsJsonObject("flac").get("hash").getAsString());
assertEquals("6EDF64F3CB1A9948C169C49712345F34", typeMap.getAsJsonObject("flac24bit").get("hash").getAsString());
assertTrue(LxKgBrowse.buildBoardSongsRequest("8888", 1).url.contains("rankid=8888"));
}

// ---------------- kg 歌单详情 ----------------

@Test
public void kgPlaylistDetailHtmlParses() throws Exception {
LxBrowse.Detail detail = LxKgBrowse.parseDetailHtml(resource("lx-browse-kg-detail.html"), SEAT);
assertEquals("乡村之旅：安静惬意·与自然同在", detail.name);
assertEquals("http://c1.kgimg.com/custom/240/20201207/20201207134716994336.jpg", detail.img);
assertTrue(detail.desc.startsWith("清晨的泥土芳香扑鼻而来"));
assertEquals(3, detail.songs.size());
assertEquals(3, detail.total);
assertFalse(detail.hasMore);
MusicSong first = detail.songs.get(0);
assertEquals("2488043", first.getExtras().get("songmid").getAsString());
assertEquals("For The Love Of God (Album Version)", first.getTitle());
assertEquals("Josh Turner、Ricky Skaggs", first.getArtist());
assertEquals("Punching Bag", first.getAlbum());
// global.data 的 duration 是毫秒，原样即毫秒（与榜内歌曲的秒口径不同）。
assertEquals(247066, first.getDurationMs());
assertKgTypes(first);
JsonObject typeMap = first.getExtras().getAsJsonObject("_types");
assertEquals("33CF606474990BF9EE93CAA41157C912", typeMap.getAsJsonObject("128k").get("hash").getAsString());
assertEquals("11D6B0AFDD7E8C9FA9F610DEF2C9CF05", typeMap.getAsJsonObject("320k").get("hash").getAsString());
assertEquals("C9D26628EC808CFD8784B85EEA1AA900", typeMap.getAsJsonObject("flac").get("hash").getAsString());
// 首曲 filesize_ape=0，不许凭空多出 ape 档。
assertFalse(typeMap.has("ape"));
}

@Test
public void kgPlaylistDetailRequestStripsPrefix() {
assertEquals("http://www2.kugou.kugou.com/yueku/v9/special/single/3339907-5-9999.html",
LxKgBrowse.buildPlaylistDetailRequest("id_3339907").url);
assertEquals("http://www2.kugou.kugou.com/yueku/v9/special/single/3339907-5-9999.html",
LxKgBrowse.buildPlaylistDetailRequest("3339907").url);
}

// ---------------- kg 歌单搜索 ----------------

@Test
public void kgSearchPlaylistsParses() throws Exception {
LxBrowse.PlaylistPage page = LxKgBrowse.parseSearchPlaylists(resource("lx-browse-kg-search.json"), 1);
assertEquals(480, page.total);
assertEquals(20, page.cards.size());
assertTrue(page.hasMore);
LxBrowse.PlaylistCard first = page.cards.get(0);
assertEquals("id_6409645", first.id);
assertEquals("周杰伦出道26周年｜播放属于我们的青春记忆", first.name);
assertEquals("酷乐推荐", first.author);
assertEquals("3765.6万", first.playCount);
assertEquals(194, first.total);
assertFalse(first.img.contains("{size}"));
assertTrue(first.img.contains("240"));
}
}
