package com.fongmi.android.tv.music;

import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 升级版67 第 3 条 mg 浏览线：对 2026-11-07 沙箱活测真实响应固件的解析验证。
 * 固件只裁条数不改字段（推荐/动态榜单为整页 payload 原样保留）。断言锁等值条数与
 * 首项命门：歌单卡 id、歌曲 copyrightId（mg 取链命门，缺一个都换不出链）、
 * 详情 ZQ24 与榜单 ZQ 两批数据都要认出 flac24bit。
 */
public class LxBrowseMg67Test {

    private static final String SEAT = "lx:test.js";

    private static String resource(String name) throws Exception {
        try (InputStream in = LxBrowseMg67Test.class.getResourceAsStream("/" + name)) {
            assertNotNull("missing test resource " + name, in);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ---------------- 推荐歌单 ----------------

    @Test
    public void recommendPlaylistsRecursiveCollect() throws Exception {
        LxBrowse.PlaylistPage page = LxMgBrowse.parseRecommendPlaylists(resource("lx-browse-mg-recommend.json"));
        assertEquals(122, page.cards.size());
        assertEquals(-1, page.total);
        assertTrue(page.hasMore);
        LxBrowse.PlaylistCard first = page.cards.get(0);
        assertEquals("mg", first.platform);
        assertEquals("235145029", first.id);
        assertEquals("燃脂「杰」奏：周氏嘻哈，暴汗开练", first.name);
        assertTrue(first.img.startsWith("https://d.musicapp.migu.cn/"));
        assertFalse(first.desc.isEmpty());
        // filterList2 口径：author/play_count/total 全无。
        assertEquals("", first.author);
        assertEquals("", first.playCount);
        assertEquals(-1, first.total);
    }

    @Test
    public void hotKindReturnsEmptyPage() throws Exception {
        LxBrowse.PlaylistPage page = LxMgBrowse.playlists(req -> {
            throw new AssertionError("HOT 不许发请求");
        }, LxBrowse.KIND_HOT, 1);
        assertTrue(page.cards.isEmpty());
        assertEquals(0, page.total);
        assertFalse(page.hasMore);
    }

    @Test
    public void recommendRequestShape() {
        LxSearch.Req req = LxMgBrowse.buildRecommendRequest(2);
        assertTrue(req.url.contains("playlist-square-recommend/v1.0?templateVersion=2&pageNo=2"));
        assertEquals("https://m.music.migu.cn/", req.headers.get("Referer"));
        assertFalse(req.isPost());
    }

    // ---------------- 排行榜 ----------------

    @Test
    public void dynamicBoardsParse() throws Exception {
        List<LxBrowse.BoardCard> boards = LxMgBrowse.parseBoards(resource("lx-browse-mg-boards.json"));
        assertEquals(9, boards.size());
        LxBrowse.BoardCard first = boards.get(0);
        assertEquals("mg", first.platform);
        assertEquals("83048887", first.id);
        assertEquals("全网热歌榜", first.name);
        assertTrue(first.img.startsWith("https://d.musicapp.migu.cn/"));
        // 动态表里也含硬编码同 id 的新歌榜，封面来自 imageUrl。
        LxBrowse.BoardCard newsong = boards.get(6);
        assertEquals("27553319", newsong.id);
        assertEquals("新歌榜", newsong.name);
        assertFalse(newsong.img.isEmpty());
    }

    @Test
    public void boardsFallbackToHardcodedOnFailure() throws Exception {
        List<LxBrowse.BoardCard> boards = LxMgBrowse.boards(req -> {
            throw new Exception("network down");
        });
        assertEquals(10, boards.size());
        assertEquals("27553319", boards.get(0).id);
        assertEquals("新歌榜", boards.get(0).name);
        assertEquals("83176390", boards.get(9).id);
        assertEquals("国风金曲榜", boards.get(9).name);
    }

    @Test
    public void boardSongsParse() throws Exception {
        LxSinger.SongPage page = LxMgBrowse.parseBoardSongs(resource("lx-browse-mg-board-songs.json"), SEAT);
        assertEquals(3, page.songs.size());
        assertEquals(3, page.total);
        assertFalse(page.hasMore);
        MusicSong first = page.songs.get(0);
        assertEquals("mg", first.getPlatform());
        assertEquals("闰月", first.getTitle());
        assertEquals("姚琛", first.getArtist());
        // 命门：copyrightId 与 songmid 都必须带走。
        assertEquals("60004000728", first.getExtras().get("copyrightId").getAsString());
        assertEquals("1144761993", first.getExtras().get("songmid").getAsString());
        assertEquals(189000, first.getDurationMs());
        // 榜单批数据 formatType 是 ZQ（非 ZQ24），同样要认出 flac24bit。
        assertTrue(first.getQualities().contains("flac24bit"));
        assertTrue(first.getQualities().contains("flac"));
        for (MusicSong song : page.songs) {
            assertFalse(song.getExtras().get("copyrightId").getAsString().isEmpty());
        }
    }

    // ---------------- 歌单详情 ----------------

    @Test
    public void playlistSongsParseV5WithZq24() throws Exception {
        LxSinger.SongPage page = LxMgBrowse.parsePlaylistSongs(resource("lx-browse-mg-playlist-songs.json"), SEAT);
        assertEquals(102, page.total);
        assertEquals(3, page.songs.size());
        assertTrue(page.hasMore);
        MusicSong first = page.songs.get(0);
        assertEquals("mg", first.getPlatform());
        assertEquals("Big Girl", first.getTitle());
        assertEquals("瘦子E.SO", first.getArtist());
        assertEquals("EARTHBOUND", first.getAlbum());
        assertEquals("69078813258", first.getExtras().get("copyrightId").getAsString());
        assertEquals("1139211310", first.getExtras().get("songmid").getAsString());
        assertEquals(215000, first.getDurationMs());
        // 详情批数据 formatType 是 ZQ24：洛雪 V5 原版漏认，我们侧必须认出 flac24bit。
        assertTrue(first.getQualities().contains("flac24bit"));
        assertTrue(first.getQualities().contains("flac"));
        assertTrue(first.getQualities().contains("320k"));
        // img3 是相对路径，按咪咕口径补域名前缀。
        assertTrue(first.getArtwork().startsWith("http://d.musicapp.migu.cn/"));
        for (MusicSong song : page.songs) {
            assertFalse(song.getExtras().get("copyrightId").getAsString().isEmpty());
        }
    }

    @Test
    public void playlistInfoParse() throws Exception {
        LxBrowse.Detail detail = LxMgBrowse.parsePlaylistInfo(resource("lx-browse-mg-playlist-info.json"));
        assertEquals("热血说唱：Make some noise！", detail.name);
        assertEquals("南方人不懂暖气香啦", detail.author);
        assertEquals("154.2万", detail.playCount);
        assertTrue(detail.img.startsWith("https://d.musicapp.migu.cn/"));
        assertFalse(detail.desc.isEmpty());
    }

    @Test
    public void playlistDetailCombinesSongsAndInfo() throws Exception {
        String songs = resource("lx-browse-mg-playlist-songs.json");
        String info = resource("lx-browse-mg-playlist-info.json");
        LxBrowse.Detail detail = LxMgBrowse.playlistDetail(req -> req.url.contains("/playlist/song/") ? songs : info,
                "234405043", 1, SEAT);
        assertEquals(3, detail.songs.size());
        assertEquals(102, detail.total);
        assertTrue(detail.hasMore);
        assertEquals("热血说唱：Make some noise！", detail.name);
        assertEquals("69078813258", detail.songs.get(0).getExtras().get("copyrightId").getAsString());
    }

    // ---------------- 歌单搜索 ----------------

    @Test
    public void searchPlaylistsParse() throws Exception {
        LxBrowse.PlaylistPage page = LxMgBrowse.parseSearchPlaylists(resource("lx-browse-mg-search-playlists.json"), 1);
        assertEquals(200, page.total);
        assertEquals(3, page.cards.size());
        assertTrue(page.hasMore);
        LxBrowse.PlaylistCard first = page.cards.get(0);
        assertEquals("mg", first.platform);
        assertEquals("233754996", first.id);
        assertEquals("周杰伦精选100首：青春百听不厌", first.name);
        assertEquals("山间啊", first.author);
        assertEquals("216.2万", first.playCount);
        assertEquals(100, first.total);
        assertTrue(first.img.startsWith("https://d.musicapp.migu.cn/"));
    }

    @Test
    public void searchPlaylistsRequestIsSignedSonglistOnly() throws Exception {
        LxSearch.Req req = LxMgBrowse.buildSearchPlaylistsRequest("周杰伦", 1);
        assertTrue(req.url.contains("searchAll?isCorrect=1&isCopyright=1"));
        assertTrue(req.url.contains("%22songlist%22%3A1"));
        assertTrue(req.url.contains("pageSize=20"));
        assertTrue(req.url.contains("pageNo=1"));
        // 签名头复用 LxMgSearch 口径：sign 必须等于同关键词同时间戳的搜索签名。
        assertEquals(LxSearchConstants.MG_DEVICE_ID, req.headers.get("deviceId"));
        assertEquals(LxMgSearch.sign("周杰伦", req.headers.get("timestamp")), req.headers.get("sign"));
        assertEquals(LxSearchConstants.MG_CHANNEL, req.headers.get("channel"));
    }
}
