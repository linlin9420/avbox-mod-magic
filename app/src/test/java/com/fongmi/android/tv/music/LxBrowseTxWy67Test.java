package com.fongmi.android.tv.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
* 升级版67 第 3 条：tx/wy 浏览线（歌单广场/歌单详情/排行榜/歌单搜索）对真实响应固件的验证。
* 固件是 2026-11-07 沙箱活测时从两家官方接口原样抓回的真实响应，只裁了条数，字段一字未改；
* 条数一律等值断言（不许只查非空——66 版曾因此放行过截断事故），首项锁命门：
* tx 的 strMediaMid、wy 的 songmid 与音质档（privileges 对位补齐后应有 flac24bit/flac/320k/128k）。
* 编排路（tx 详情主→备用回退、tx 榜单 period 刮取、wy 详情 trackIds→song/detail 补全、
* wy 榜单两步）用假 Fetcher 按 URL 分发固件验证，不打真网。
*/
public class LxBrowseTxWy67Test {

private static final String SEAT = "lx:test.js";

private static String resource(String name) throws Exception {
try (InputStream in = LxBrowseTxWy67Test.class.getResourceAsStream("/" + name)) {
assertNotNull("missing test resource " + name, in);
return new String(in.readAllBytes(), StandardCharsets.UTF_8);
}
}

/** 记录型假 Fetcher：按 URL 关键字分发响应体，并留住最后一个请求供断言。 */
private static class FakeFetcher implements LxBrowseSearch.Fetcher {
final List<String[]> routes = new ArrayList<>();
LxSearch.Req lastReq;
int calls;

FakeFetcher on(String urlPart, String response) {
routes.add(new String[]{urlPart, response});
return this;
}

@Override
public String execute(LxSearch.Req req) throws Exception {
calls++;
lastReq = req;
for (String[] route: routes) {
if (req.url.contains(route[0])) return route[1];
}
throw new Exception("no fake route for " + req.url);
}
}

// ---------------- tx：歌单段 ----------------

@Test
public void txRecommendParses() throws Exception {
LxBrowse.PlaylistPage page = LxTxBrowse.parseRecommend(resource("lx-browse-tx-recommend.json"), 1);
assertEquals(400, page.total);
assertEquals(3, page.cards.size());
assertFalse(page.hasMore); // 本页只裁到 3 条，未满 36 条的 Feed 口径
LxBrowse.PlaylistCard card = page.cards.get(0);
assertEquals("tx", card.platform);
assertEquals("7922374693", card.id);
assertEquals("999+首抖音热歌：火爆全网超好听", card.name);
assertEquals("张大佛爷", card.author);
assertEquals(1190, card.total);
assertFalse(card.img.isEmpty());
assertFalse(card.playCount.isEmpty());
}

@Test
public void txHotCategoryParses() throws Exception {
LxBrowse.PlaylistPage page = LxTxBrowse.parseCategory(resource("lx-browse-tx-hot.json"), 1);
assertEquals(949, page.total);
assertEquals(3, page.cards.size());
assertTrue(page.hasMore);
LxBrowse.PlaylistCard card = page.cards.get(0);
assertEquals("9607499637", card.id);
assertEquals("相信音乐官方精选", card.name);
assertEquals(200, card.total);
}

@Test
public void txPlaylistsDispatchByKind() throws Exception {
// 真实请求里 data 是 URL 编码的，假 Fetcher 按解码后的明文关键字分发：
LxBrowseSearch.Fetcher decoding = req -> {
String decoded = URLDecoder.decode(req.url, "UTF-8");
if (decoded.contains("GetRecommendWhole")) return resource("lx-browse-tx-recommend.json");
if (decoded.contains("get_category_content")) return resource("lx-browse-tx-hot.json");
throw new Exception("unexpected " + decoded);
};
assertEquals(400, LxTxBrowse.playlists(decoding, LxBrowse.KIND_RECOMMEND, 1).total);
LxBrowse.PlaylistPage hot = LxTxBrowse.playlists(decoding, LxBrowse.KIND_HOT, 1);
assertEquals(949, hot.total);
assertEquals("9607499637", hot.cards.get(0).id);
}

@Test
public void txRecommendAndHotRequestShapes() throws Exception {
String recUrl = URLDecoder.decode(LxTxBrowse.buildRecommendRequest(2).url, "UTF-8");
assertTrue(recUrl.contains("musicu.fcg"));
assertTrue(recUrl.contains("GetRecommendWhole"));
assertTrue(recUrl.contains("\"From\":36"));
String hotUrl = URLDecoder.decode(LxTxBrowse.buildCategoryRequest(3317, 1).url, "UTF-8");
assertTrue(hotUrl.contains("get_category_content"));
assertTrue(hotUrl.contains("\"category_id\":3317"));
}

// ---------------- tx：歌单详情 ----------------

@Test
public void txPlaylistDetailParses() throws Exception {
LxBrowse.Detail detail = LxTxBrowse.parsePlaylistDetail(resource("lx-browse-tx-detail.json"), SEAT);
assertEquals("999+首抖音热歌：火爆全网超好听", detail.name);
assertEquals("张大佛爷", detail.author);
assertEquals("89.2万", detail.playCount);
assertEquals(3, detail.total);
assertEquals(3, detail.songs.size());
assertFalse(detail.hasMore);
MusicSong song = detail.songs.get(0);
assertEquals("004VBMk71TdUuR", song.getExtras().get("songmid").getAsString());
assertEquals("002VQYsr4e74CW", song.getExtras().get("strMediaMid").getAsString());
assertEquals("我好像在哪见过你", song.getTitle());
assertEquals("薛之谦", song.getArtist());
for (MusicSong s: detail.songs) {
assertFalse(s.getExtras().get("strMediaMid").getAsString().isEmpty());
}
}

@Test
public void txPlaylistDetailBackupParses() throws Exception {
LxBrowse.Detail detail = LxTxBrowse.parsePlaylistDetailBackup(resource("lx-browse-tx-detail-backup.json"), SEAT);
assertEquals("999+首抖音热歌：火爆全网超好听", detail.name);
assertEquals(1190, detail.total);
assertEquals(3, detail.songs.size());
assertEquals("002VQYsr4e74CW", detail.songs.get(0).getExtras().get("strMediaMid").getAsString());
}

@Test
public void txPlaylistDetailFallsBackWhenMainFails() throws Exception {
FakeFetcher fetcher = new FakeFetcher()
.on("fcg_ucc_getcdinfo_byids_cp", "{\"code\":0,\"subcode\":1}")
.on("musicu.fcg", resource("lx-browse-tx-detail-backup.json"));
LxBrowse.Detail detail = LxTxBrowse.playlistDetail(fetcher, "7922374693", 1, SEAT);
assertEquals(2, fetcher.calls);
assertEquals(1190, detail.total);
assertEquals(3, detail.songs.size());
// 主路径失败判定：subcode 非 0 的响应必须被 parsePlaylistDetail 拒绝
try {
LxTxBrowse.parsePlaylistDetail("{\"code\":0,\"subcode\":1}", SEAT);
fail("subcode!= 0 must throw");
} catch (Exception expected) {
// expected
}
}

// ---------------- tx：排行榜 ----------------

@Test
public void txBoardsDynamicParses() throws Exception {
List<LxBrowse.BoardCard> boards = LxTxBrowse.parseBoards(resource("lx-browse-tx-boards.json"));
// 动态表 25 条，排除 id=201 的 MV 榜后 24 条
assertEquals(24, boards.size());
LxBrowse.BoardCard first = boards.get(0);
assertEquals("4", first.id);
assertEquals("流行指数榜", first.name);
assertTrue(first.img.contains("y.gtimg.cn"));
for (LxBrowse.BoardCard board: boards) {
assertFalse("201".equals(board.id));
assertTrue(board.name.endsWith("榜"));
assertFalse(board.img.isEmpty());
}
}

@Test
public void txBoardsFallbackHardcoded() throws Exception {
List<LxBrowse.BoardCard> boards = LxTxBrowse.boards(req -> {
throw new Exception("offline");
});
assertEquals(25, boards.size());
assertEquals("4", boards.get(0).id);
assertEquals("流行指数榜", boards.get(0).name);
assertEquals("131", boards.get(24).id);
}

private static final String TX_TOP_HTML_SNIPPET =
"<i class=\"play_cover__btn c_tx_link js_icon_play\" data-listkey=\"top_62\" data-listname=\"飙升榜\" data-tid=\"top/62\" data-date=\"2026-11-07\" title=\"播放\">播放</i>"
+ "<i class=\"play_cover__btn c_tx_link js_icon_play\" data-listkey=\"top_26\" data-listname=\"热歌榜\" data-tid=\"top/26\" data-date=\"2026-11-07\" title=\"播放\">播放</i>"
+ "<i class=\"play_cover__btn c_tx_link js_icon_play\" data-listkey=\"top_27\" data-listname=\"新歌榜\" data-tid=\"top/27\" data-date=\"2026-11-07\" title=\"播放\">播放</i>";

@Test
public void txPeriodsParse() {
Map<String, String> periods = LxTxBrowse.parsePeriods(TX_TOP_HTML_SNIPPET);
assertEquals(3, periods.size());
assertEquals("2026-11-07", periods.get("26"));
assertEquals("2026-11-07", periods.get("62"));
}

@Test
public void txBoardSongsParseAndFlow() throws Exception {
LxSinger.SongPage page = LxTxBrowse.parseBoardSongs(resource("lx-browse-tx-board-songs.json"), SEAT);
assertEquals(3, page.total);
assertEquals(3, page.songs.size());
assertFalse(page.hasMore);
MusicSong song = page.songs.get(0);
assertEquals("天龙八部之宿敌", song.getTitle());
assertEquals("002AW4wE1YtsXz", song.getExtras().get("strMediaMid").getAsString());

// 编排：先刮 period 页、再 POST GetDetail，请求体必须带对的 topid/period
FakeFetcher fetcher = new FakeFetcher()
.on("top.html", TX_TOP_HTML_SNIPPET)
.on("musicu.fcg", resource("lx-browse-tx-board-songs.json"));
LxSinger.SongPage flowed = LxTxBrowse.boardSongs(fetcher, "26", 1, SEAT);
assertEquals(3, flowed.songs.size());
assertNotNull(fetcher.lastReq);
assertTrue(fetcher.lastReq.isPost());
assertTrue(fetcher.lastReq.body.contains("\"topid\":26"));
assertTrue(fetcher.lastReq.body.contains("\"period\":\"2026-11-07\""));
assertTrue(fetcher.lastReq.body.contains("\"num\":300"));
}

// ---------------- tx：歌单搜索 ----------------

@Test
public void txSearchPlaylistsParses() throws Exception {
LxBrowse.PlaylistPage page = LxTxBrowse.parseSearchPlaylists(resource("lx-browse-tx-search.json"), 1);
assertEquals(51471, page.total);
assertEquals(19, page.cards.size());
assertTrue(page.hasMore);
LxBrowse.PlaylistCard card = page.cards.get(0);
assertEquals("3805603854", card.id);
assertEquals("周杰伦歌曲大全！一张歌单全听完", card.name);
assertEquals("歌单狂魔", card.author);
assertEquals(223, card.total);
LxSearch.Req req = LxTxBrowse.buildSearchPlaylistsRequest("周杰伦", 2);
assertTrue(req.url.contains("page_no=1"));
assertTrue(req.url.contains("client_music_search_songlist"));
assertEquals("http://y.qq.com/portal/search.html", req.headers.get("Referer"));
}

// ---------------- wy：加密 ----------------

@Test
public void wyWeapiFormMatchesNodeVector() throws Exception {
String paramJson = LxWyBrowse.buildPlaylistListParamJson(1);
assertEquals("{\"cat\":\"全部\",\"order\":\"hot\",\"limit\":30,\"offset\":0,\"total\":true}", paramJson);
String form = LxWyBrowse.weapiForm(paramJson, "0123456789abcdef");
String[] parts = form.split("&");
assertEquals(2, parts.length);
String params = URLDecoder.decode(parts[0].substring("params=".length()), "UTF-8");
assertEquals("OzhZcVNsBgBCGF+XcDtA5OUCKlyum2z3AjDrxuTs/lUDcNv90DXCwY2sbjSsWzT0NDcTTAZFQN9AgZE45pC2P9UhEk1GPE75iGK/NGiuIC5+P7H89uiMpBNRw2NiM+2ABoWy5H2l38VBMxxcH13unQ==", params);
String encSecKey = parts[1].substring("encSecKey=".length());
assertEquals("35701388baf89fed412e11269b9c76625d095ecaf17f03fa018abe19ea2d38b949debf242ee39a71ca1f6cda71b1b86a45aa909ee27f7e78e267d34e732f0de948206c3340a788d0003372183e2f753c1f78b66ac23d134ac1fc9b993156520ea826b8aa89a962d4491b4b8d7e08738e1da9b07aa39bf4a7ef0b1c210728cd52", encSecKey);
assertEquals(256, encSecKey.length());
}

@Test
public void wyLinuxapiFormMatchesNodeVector() throws Exception {
String payload = LxWyBrowse.buildLinuxDetailPayloadJson("123");
assertEquals("{\"method\":\"POST\",\"url\":\"https://music.163.com/api/v3/playlist/detail\",\"params\":{\"id\":\"123\",\"n\":100000,\"s\":8}}", payload);
assertEquals("eparams=A0D9583F4C5FF68DE851D2893A49DE98FAFB24399F27B4F7E74C64B6FC49A965CFA972FA5EA3D6247CD6247C8198CB87193DFC37756896DF3666AE409ED93B3934F099F173733DD2A2271FA1255205595434A898C3B4B385BFF931EF21EFEF9F5A134974CC3163421131C7065B6A0C3D",
LxWyBrowse.linuxapiForm(payload));
LxSearch.Req req = LxWyBrowse.buildLinuxDetailRequest("123");
assertTrue(req.url.contains("api/linux/forward"));
assertEquals("MUSIC_U=", req.headers.get("Cookie"));
}

// ---------------- wy：歌单广场 ----------------

@Test
public void wyPlaylistListParses() throws Exception {
LxBrowse.PlaylistPage page = LxWyBrowse.parsePlaylistList(resource("lx-browse-wy-list.json"), 1);
assertEquals(688, page.total);
assertEquals(3, page.cards.size());
assertTrue(page.hasMore);
LxBrowse.PlaylistCard card = page.cards.get(0);
assertEquals("wy", card.platform);
assertEquals("18309787841", card.id);
assertEquals("【高能量轻音】清新宁静 治愈磁场 明亮自然", card.name);
assertEquals("洛米Gemini", card.author);
assertEquals("4.5万", card.playCount);
assertEquals(79, card.total);
assertFalse(card.img.isEmpty());
}

@Test
public void wyRecommendIsEmpty() throws Exception {
LxBrowse.PlaylistPage page = LxWyBrowse.playlists(req -> {
throw new Exception("must not fetch for wy recommend");
}, LxBrowse.KIND_RECOMMEND, 1);
assertEquals(0, page.total);
assertEquals(0, page.cards.size());
}

// ---------------- wy：歌单详情 ----------------

@Test
public void wyPlaylistInfoParsesTrackIds() throws Exception {
LxWyBrowse.PlaylistInfo info = LxWyBrowse.parsePlaylistInfo(resource("lx-browse-wy-detail.json"));
assertEquals("【高能量轻音】清新宁静 治愈磁场 明亮自然", info.head.name);
assertEquals("洛米Gemini", info.head.author);
assertEquals("4.5万", info.head.playCount);
// tracks 只回前 10 首的坑：数 trackIds 不数 tracks
assertEquals(79, info.trackIds.size());
assertEquals("3441060876", info.trackIds.get(0));
assertEquals(79, info.head.total);
}

@Test
public void wySongDetailPairsPrivileges() throws Exception {
List<MusicSong> songs = LxWyBrowse.parseSongDetail(resource("lx-browse-wy-songdetail.json"), SEAT);
assertEquals(3, songs.size());
MusicSong song = songs.get(0);
assertEquals("3441060876", song.getExtras().get("songmid").getAsString());
assertEquals("望月谣", song.getTitle());
assertEquals("洛米Gemini、凌晨一点的莱茵猫", song.getArtist());
assertTrue(song.getQualities().contains("flac24bit"));
assertTrue(song.getQualities().contains("flac"));
assertTrue(song.getQualities().contains("320k"));
assertTrue(song.getQualities().contains("128k"));
assertTrue(song.getDurationMs() > 0);
for (MusicSong s: songs) {
assertFalse(s.getExtras().get("songmid").getAsString().isEmpty());
assertFalse(s.getQualities().isEmpty());
}
}

@Test
public void wySongDetailPairsPrivilegesByIdWhenMisaligned() throws Exception {
// 把固件的 privileges 顺序打乱（最后一首挪到第一位），解析必须按 id 回查对位而不是按错位下标
JsonObject root = JsonParser.parseString(resource("lx-browse-wy-songdetail.json")).getAsJsonObject();
JsonArray privileges = root.getAsJsonArray("privileges");
JsonArray shuffled = new JsonArray();
shuffled.add(privileges.get(2));
shuffled.add(privileges.get(0));
shuffled.add(privileges.get(1));
root.add("privileges", shuffled);
List<MusicSong> songs = LxWyBrowse.parseSongDetail(root.toString(), SEAT);
assertEquals(3, songs.size());
assertEquals("3441060876", songs.get(0).getExtras().get("songmid").getAsString());
assertTrue(songs.get(0).getQualities().contains("flac24bit"));
}

@Test
public void wyPlaylistDetailFlow() throws Exception {
FakeFetcher fetcher = new FakeFetcher()
.on("api/linux/forward", resource("lx-browse-wy-detail.json"))
.on("v3/song/detail", resource("lx-browse-wy-songdetail.json"));
LxBrowse.Detail detail = LxWyBrowse.playlistDetail(fetcher, "18309787841", 1, SEAT);
assertEquals(2, fetcher.calls);
assertEquals("【高能量轻音】清新宁静 治愈磁场 明亮自然", detail.name);
assertEquals(79, detail.total);
assertEquals(3, detail.songs.size());
assertFalse(detail.hasMore);
}

// ---------------- wy：排行榜 ----------------

@Test
public void wyBoardsDynamicParses() throws Exception {
List<LxBrowse.BoardCard> boards = LxWyBrowse.parseBoards(resource("lx-browse-wy-boards.json"));
assertEquals(3, boards.size());
LxBrowse.BoardCard first = boards.get(0);
assertEquals("19723756", first.id);
assertEquals("飙升榜", first.name);
assertTrue(first.img.startsWith("https://p1.music.126.net"));
}

@Test
public void wyBoardsFallbackHardcoded() throws Exception {
List<LxBrowse.BoardCard> boards = LxWyBrowse.boards(req -> {
throw new Exception("offline");
});
assertEquals(42, boards.size());
assertEquals("19723756", boards.get(0).id);
assertEquals("3778678", boards.get(3).id);
assertEquals("7785091694", boards.get(41).id);
}

@Test
public void wyBoardSongsFlow() throws Exception {
List<String> trackIds = LxWyBrowse.parseTrackIds(resource("lx-browse-wy-board-detail.json"));
assertEquals(5, trackIds.size());
FakeFetcher fetcher = new FakeFetcher()
.on("v3/playlist/detail", resource("lx-browse-wy-board-detail.json"))
.on("v3/song/detail", resource("lx-browse-wy-songdetail.json"));
LxSinger.SongPage page = LxWyBrowse.boardSongs(fetcher, "3778678", 1, SEAT);
assertEquals(2, fetcher.calls);
assertEquals(3, page.total);
assertEquals(3, page.songs.size());
assertFalse(page.hasMore);
assertEquals("3441060876", page.songs.get(0).getExtras().get("songmid").getAsString());
}

// ---------------- wy：歌单搜索 ----------------

@Test
public void wySearchPlaylistsParses() throws Exception {
LxBrowse.PlaylistPage page = LxWyBrowse.parseSearchPlaylists(resource("lx-browse-wy-search.json"), 1);
assertEquals(463, page.total);
assertEquals(20, page.cards.size());
assertTrue(page.hasMore);
LxBrowse.PlaylistCard card = page.cards.get(0);
assertEquals("6792103822", card.id);
assertEquals("周杰伦-Jay 『网易云精选』", card.name);
assertEquals("Buradarrr", card.author);
assertEquals(144, card.total);
assertEquals("{\"s\":\"周杰伦\",\"type\":1000,\"limit\":20,\"total\":true,\"offset\":0}",
LxWyBrowse.buildSearchPlaylistsParamJson("周杰伦", 1, 20));
LxSearch.Req req = LxWyBrowse.buildSearchPlaylistsRequest("周杰伦", 1);
assertTrue(req.isPost());
assertTrue(req.body.startsWith("params="));
}
}
