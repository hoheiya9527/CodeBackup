package xyz.doikki.videoplayer.fs;

import android.content.ContentResolver;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Bundle;
import android.view.Surface;
import android.view.SurfaceHolder;

import com.debugly.fsplayer.player.FSMeta;
import com.debugly.fsplayer.player.FSPlayer;
import com.debugly.fsplayer.player.IMediaPlayer;
import com.debugly.fsplayer.player.misc.ITrackInfo;
import com.github.tvbox.osc.util.PlayerHelper;

import java.util.ArrayList;
import java.util.Map;

import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.player.VideoViewManager;

/**
 * FSPlayer 播放内核封装：基于 IJKPlayer 延续实现，升级到 FFmpeg 8 并保留完整音视频解码能力。
 */
public class FsPlayer extends AbstractPlayer implements IMediaPlayer.OnErrorListener,
        IMediaPlayer.OnCompletionListener, IMediaPlayer.OnInfoListener,
        IMediaPlayer.OnBufferingUpdateListener, IMediaPlayer.OnPreparedListener,
        IMediaPlayer.OnVideoSizeChangedListener, IMediaPlayer.OnSeekCompleteListener,
        FSPlayer.OnNativeInvokeListener {

    protected FSPlayer mMediaPlayer;
    private int mBufferedPercent;
    protected final Context mAppContext;

    public FsPlayer(Context context) {
        mAppContext = context;
    }

    @Override
    public void initPlayer() {
        mMediaPlayer = new FSPlayer();
        FSPlayer.native_setLogLevel(VideoViewManager.getConfig().mIsEnableLog ? FSPlayer.IJK_LOG_INFO : FSPlayer.IJK_LOG_SILENT);
        setOptions();
        mMediaPlayer.setOnErrorListener(this);
        mMediaPlayer.setOnCompletionListener(this);
        mMediaPlayer.setOnInfoListener(this);
        mMediaPlayer.setOnBufferingUpdateListener(this);
        mMediaPlayer.setOnPreparedListener(this);
        mMediaPlayer.setOnVideoSizeChangedListener(this);
        mMediaPlayer.setOnSeekCompleteListener(this);
        mMediaPlayer.setOnNativeInvokeListener(this);
    }

    @Override
    public boolean shouldDeferResumeSeekUntilRendered() {
        // 延迟到首帧渲染后再执行恢复进度 seek，确保解码和渲染管线已经就绪
        return true;
    }

    @Override
    public boolean isHdrContent() {
        try {
            if (mMediaPlayer == null) {
                return false;
            }
            // MediaCodec 零拷贝路径下 native 的 hdr_content 判定缺失（HDR 会被当 SDR 显示），
            // 改为从流元数据判定：BT.2020 色域或 PQ/HLG 传输函数即视为 HDR 内容。
            Bundle mediaMeta = mMediaPlayer.getMediaMeta();
            if (mediaMeta != null) {
                ArrayList<Bundle> streams = mediaMeta.getParcelableArrayList(FSMeta.IJKM_KEY_STREAMS);
                if (streams != null) {
                    for (Bundle stream : streams) {
                        if (stream == null) continue;
                        String type = stream.getString(FSMeta.IJKM_KEY_TYPE);
                        if (!FSMeta.IJKM_VAL_TYPE__VIDEO.equals(type)) continue;
                        String transfer = stream.getString(FSMeta.IJKM_KEY_COLOR_TRANSFER);
                        String primaries = stream.getString(FSMeta.IJKM_KEY_COLOR_PRIMARIES);
                        if ("pq".equals(transfer) || "arib-std-b67".equals(transfer)
                                || "bt2020".equals(primaries)) {
                            return true;
                        }
                    }
                }
            }
            return mMediaPlayer.isHDRContent();
        } catch (Throwable th) {
            return false;
        }
    }

    @Override
    public void setOptions() {
    }

    @Override
    public void setDataSource(String path, Map<String, String> headers) {
        try {
            Uri uri = Uri.parse(path);
            String scheme = uri.getScheme();
            if (ContentResolver.SCHEME_ANDROID_RESOURCE.equals(scheme)) {
                FsRawDataSourceProvider rawDataSourceProvider = FsRawDataSourceProvider.create(mAppContext, uri);
                if (rawDataSourceProvider != null) {
                    mMediaPlayer.setDataSource(rawDataSourceProvider);
                }
            } else if (ContentResolver.SCHEME_FILE.equals(scheme) || ContentResolver.SCHEME_CONTENT.equals(scheme)) {
                mMediaPlayer.setDataSource(mAppContext, uri);
            } else {
                mMediaPlayer.setDataSource(path);
            }
        } catch (Exception e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void setDataSource(AssetFileDescriptor fd) {
        try {
            mMediaPlayer.setDataSource(new FsRawDataSourceProvider(fd));
        } catch (Exception e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void pause() {
        try {
            mMediaPlayer.pause();
        } catch (IllegalStateException e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void start() {
        try {
            mMediaPlayer.start();
        } catch (IllegalStateException e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void stop() {
        try {
            mMediaPlayer.stop();
        } catch (IllegalStateException e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void prepareAsync() {
        try {
            mMediaPlayer.prepareAsync();
        } catch (IllegalStateException e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void reset() {
        mMediaPlayer.reset();
        mMediaPlayer.setOnVideoSizeChangedListener(this);
        setOptions();
    }

    @Override
    public boolean isPlaying() {
        return mMediaPlayer.isPlaying();
    }

    @Override
    public void seekTo(long time) {
        try {
            mMediaPlayer.seekTo(time);
        } catch (IllegalStateException e) {
            mPlayerEventListener.onError(-1, PlayerHelper.getRootCauseMessage(e));
        }
    }

    @Override
    public void release() {
        mMediaPlayer.setOnErrorListener(null);
        mMediaPlayer.setOnCompletionListener(null);
        mMediaPlayer.setOnInfoListener(null);
        mMediaPlayer.setOnBufferingUpdateListener(null);
        mMediaPlayer.setOnPreparedListener(null);
        mMediaPlayer.setOnVideoSizeChangedListener(null);
        mMediaPlayer.setOnSeekCompleteListener(null);
        mMediaPlayer.setOnNativeInvokeListener(null);
        new Thread() {
            @Override
            public void run() {
                try {
                    mMediaPlayer.release();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        }.start();
    }

    @Override
    public long getCurrentPosition() {
        return mMediaPlayer.getCurrentPosition();
    }

    @Override
    public long getDuration() {
        return mMediaPlayer.getDuration();
    }

    @Override
    public int getBufferedPercentage() {
        return mBufferedPercent;
    }

    @Override
    public void setSurface(Surface surface) {
        mMediaPlayer.setSurface(surface);
    }

    @Override
    public void setDisplay(SurfaceHolder holder) {
        mMediaPlayer.setDisplay(holder);
    }

    @Override
    public void setVolume(float v1, float v2) {
        mMediaPlayer.setVolume(v1, v2);
    }

    @Override
    public void setLooping(boolean isLooping) {
        mMediaPlayer.setLooping(isLooping);
    }

    @Override
    public void setSpeed(float speed) {
        mMediaPlayer.setSpeed(speed);
    }

    @Override
    public float getSpeed() {
        return mMediaPlayer.getSpeed();
    }

    @Override
    public long getTcpSpeed() {
        return mMediaPlayer == null ? 0 : mMediaPlayer.getTcpSpeed();
    }

    @Override
    public boolean onError(IMediaPlayer mp, int what, int extra) {
        mPlayerEventListener.onError(-1, "未知播放错误");
        return true;
    }

    @Override
    public void onCompletion(IMediaPlayer mp) {
        mPlayerEventListener.onCompletion();
    }

    @Override
    public boolean onInfo(IMediaPlayer mp, int what, int extra) {
        mPlayerEventListener.onInfo(what, extra);
        return true;
    }

    @Override
    public void onBufferingUpdate(IMediaPlayer mp, int percent) {
        mBufferedPercent = percent;
    }

    @Override
    public void onPrepared(IMediaPlayer mp) {
        mPlayerEventListener.onPrepared();
        // 修复播放纯音频时状态出错问题
        if (!isVideo()) {
            mPlayerEventListener.onInfo(AbstractPlayer.MEDIA_INFO_RENDERING_START, 0);
        }
    }

    private boolean isVideo() {
        ITrackInfo[] trackInfo = mMediaPlayer.getTrackInfo();
        if (trackInfo == null) {
            return false;
        }
        for (ITrackInfo info : trackInfo) {
            if (info.getTrackType() == ITrackInfo.MEDIA_TRACK_TYPE_VIDEO) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onVideoSizeChanged(IMediaPlayer mp, int width, int height, int sarNum, int sarDen) {
        int videoWidth = mp.getVideoWidth();
        int videoHeight = mp.getVideoHeight();
        if (videoWidth != 0 && videoHeight != 0) {
            mPlayerEventListener.onVideoSizeChanged(videoWidth, videoHeight);
        }
    }

    @Override
    public void onSeekComplete(IMediaPlayer mp) {
        mPlayerEventListener.onSeekComplete();
    }

    @Override
    public boolean onNativeInvoke(int what, Bundle args) {
        return true;
    }
}
