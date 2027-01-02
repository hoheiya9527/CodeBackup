package com.github.tvbox.osc.util.live;

import com.github.tvbox.osc.bean.LiveChannelGroup;
import com.github.tvbox.osc.bean.LiveChannelItem;

import java.util.ArrayList;
import java.util.List;

/**
 * 内置的「央视网」直播分组。
 * 央视直播流带有 CDRM 保护，无法直接交给 Exo/IJK 解码，
 * 因此每个频道只保存官方直播页地址，由应用内嵌 WebView 播放官方网页播放器。
 */
public final class CctvLiveSource {

    public static final String GROUP_NAME = "央视网";

    private static final String[][] CHANNELS = {
            {"CCTV-1 综合", "https://tv.cctv.com/live/cctv1/"},
            {"CCTV-2 财经", "https://tv.cctv.com/live/cctv2/"},
            {"CCTV-3 综艺", "https://tv.cctv.com/live/cctv3/"},
            {"CCTV-4 中文国际", "https://tv.cctv.com/live/cctv4/"},
            {"CCTV-5 体育", "https://tv.cctv.com/live/cctv5/"},
            {"CCTV-5+ 体育赛事", "https://tv.cctv.com/live/cctv5plus/"},
            {"CCTV-6 电影", "https://tv.cctv.com/live/cctv6/"},
            {"CCTV-7 国防军事", "https://tv.cctv.com/live/cctv7/"},
            {"CCTV-8 电视剧", "https://tv.cctv.com/live/cctv8/"},
            {"CCTV-9 纪录", "https://tv.cctv.com/live/cctvjilu/"},
            {"CCTV-10 科教", "https://tv.cctv.com/live/cctv10/"},
            {"CCTV-11 戏曲", "https://tv.cctv.com/live/cctv11/"},
            {"CCTV-12 社会与法", "https://tv.cctv.com/live/cctv12/"},
            {"CCTV-13 新闻", "https://tv.cctv.com/live/cctv13/"},
            {"CCTV-14 少儿", "https://tv.cctv.com/live/cctvchild/"},
            {"CCTV-15 音乐", "https://tv.cctv.com/live/cctv15/"},
            {"CCTV-16 奥林匹克", "https://tv.cctv.com/live/cctv16/"},
            {"CCTV-17 农业农村", "https://tv.cctv.com/live/cctv17/"},
            {"CCTV-4 中文国际欧洲", "https://tv.cctv.com/live/cctveurope/index.shtml"},
            {"CCTV-4 中文国际美洲", "https://tv.cctv.com/live/cctvamerica/"}
    };

    private CctvLiveSource() {
    }

    /**
     * 生成置顶的直播分组列表：内置「央视网」分组始终排在第一位。
     * 若配置源中已有同名「央视网」分组，则把它的频道并入内置分组，避免出现两个同名分组。
     * 返回的列表已经重新编排分组序号、频道序号和全局频道号。
     */
    public static List<LiveChannelGroup> prependTo(List<LiveChannelGroup> sourceGroups) {
        List<LiveChannelGroup> result = new ArrayList<>();
        LiveChannelGroup builtInGroup = createGroup();
        if (sourceGroups != null) {
            for (LiveChannelGroup group : sourceGroups) {
                if (group == null) {
                    continue;
                }
                if (isBuiltInGroup(group)) {
                    continue;
                }
                boolean mergeableGroup = GROUP_NAME.equals(group.getGroupName())
                        && (group.getGroupPassword() == null || group.getGroupPassword().isEmpty());
                if (mergeableGroup) {
                    if (group.getLiveChannels() != null) {
                        builtInGroup.getLiveChannels().addAll(group.getLiveChannels());
                    }
                } else {
                    result.add(group);
                }
            }
        }
        result.add(0, builtInGroup);
        renumber(result);
        return result;
    }

    public static LiveChannelGroup createGroup() {
        LiveChannelGroup group = new LiveChannelGroup();
        group.setGroupName(GROUP_NAME);
        group.setGroupPassword("");
        ArrayList<LiveChannelItem> channels = new ArrayList<>();
        for (String[] definition : CHANNELS) {
            LiveChannelItem item = new LiveChannelItem();
            item.setChannelName(definition[0]);
            ArrayList<String> urls = new ArrayList<>();
            urls.add(definition[1]);
            item.setChannelUrls(urls);
            ArrayList<String> sourceNames = new ArrayList<>();
            sourceNames.add("源1");
            item.setChannelSourceNames(sourceNames);
            item.setSourceIndex(0);
            item.setWebPlayback(true);
            channels.add(item);
        }
        group.setLiveChannels(channels);
        return group;
    }

    private static boolean isBuiltInGroup(LiveChannelGroup group) {
        if (!GROUP_NAME.equals(group.getGroupName()) || group.getLiveChannels() == null
                || group.getLiveChannels().isEmpty()) {
            return false;
        }
        for (LiveChannelItem item : group.getLiveChannels()) {
            if (!item.isWebPlayback()) {
                return false;
            }
        }
        return true;
    }

    private static void renumber(List<LiveChannelGroup> groups) {
        int groupIndex = 0;
        int channelNum = 0;
        for (LiveChannelGroup group : groups) {
            group.setGroupIndex(groupIndex++);
            ArrayList<LiveChannelItem> channels = group.getLiveChannels();
            if (channels == null) {
                continue;
            }
            int channelIndex = 0;
            for (LiveChannelItem item : channels) {
                item.setChannelIndex(channelIndex++);
                item.setChannelNum(++channelNum);
            }
        }
    }
}
