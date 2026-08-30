using System;
using System.IO;
using System.Net;
using System.Text;
using System.Threading.Tasks;
using Windows.Media.Control;
using Windows.Storage.Streams;

namespace WindowsMediaBridge
{
    class Program
    {
        static byte[] cachedThumb = new byte[0];
        static string lastSongKey = "";

        static void Main(string[] args)
        {
            HttpListener listener = new HttpListener();
            listener.Prefixes.Add("http://127.0.0.1:25588/");
            try
            {
                listener.Start();
            }
            catch
            {
                return;
            }

            Task.Run(async () =>
            {
                while (listener.IsListening)
                {
                    try
                    {
                        var context = await listener.GetContextAsync();
                        ProcessRequest(context);
                    }
                    catch { }
                }
            }).Wait();
        }

        static async void ProcessRequest(HttpListenerContext context)
        {
            try
            {
                var req = context.Request;
                var res = context.Response;
                res.Headers.Add("Access-Control-Allow-Origin", "*");

                string path = req.Url.AbsolutePath;

                if (path == "/cover")
                {
                    if (cachedThumb != null && cachedThumb.Length > 0)
                    {
                        res.ContentType = "image/jpeg";
                        res.ContentLength64 = cachedThumb.Length;
                        await res.OutputStream.WriteAsync(cachedThumb, 0, cachedThumb.Length);
                    }
                    else
                    {
                        res.StatusCode = 404;
                    }
                    res.Close();
                    return;
                }

                var mgr = await WindowsRuntimeSystemExtensions.AsTask(GlobalSystemMediaTransportControlsSessionManager.RequestAsync());
                var session = mgr != null ? mgr.GetCurrentSession() : null;

                if (path == "/command")
                {
                    string cmd = req.QueryString["cmd"];
                    if (session != null)
                    {
                        if (cmd == "playPause") await WindowsRuntimeSystemExtensions.AsTask(session.TryTogglePlayPauseAsync());
                        else if (cmd == "next") await WindowsRuntimeSystemExtensions.AsTask(session.TrySkipNextAsync());
                        else if (cmd == "previous") await WindowsRuntimeSystemExtensions.AsTask(session.TrySkipPreviousAsync());
                    }
                    byte[] okBuf = Encoding.UTF8.GetBytes("{\"status\":\"ok\"}");
                    res.ContentType = "application/json";
                    await res.OutputStream.WriteAsync(okBuf, 0, okBuf.Length);
                    res.Close();
                    return;
                }

                // Default: /state
                bool hasSong = false;
                bool isPaused = true;
                string title = "";
                string author = "";
                string album = "";
                string coverUrl = "";
                long duration = 0;
                long progress = 0;
                double progressPercent = 0.0;

                if (session != null)
                {
                    var props = await WindowsRuntimeSystemExtensions.AsTask(session.TryGetMediaPropertiesAsync());
                    var playback = session.GetPlaybackInfo();
                    var timeline = session.GetTimelineProperties();

                    if (props != null && !string.IsNullOrEmpty(props.Title))
                    {
                        hasSong = true;
                        title = props.Title;
                        author = props.Artist != null ? props.Artist : "";
                        album = props.AlbumTitle != null ? props.AlbumTitle : "";

                        string songKey = title + "_" + author;
                        if (songKey != lastSongKey)
                        {
                            lastSongKey = songKey;
                            cachedThumb = new byte[0];
                            if (props.Thumbnail != null)
                            {
                                try
                                {
                                    using (var stream = await WindowsRuntimeSystemExtensions.AsTask(props.Thumbnail.OpenReadAsync()))
                                    using (var netStream = WindowsRuntimeStreamExtensions.AsStreamForRead(stream))
                                    using (var ms = new MemoryStream())
                                    {
                                        await netStream.CopyToAsync(ms);
                                        cachedThumb = ms.ToArray();
                                    }
                                }
                                catch { }
                            }
                        }

                        if (cachedThumb != null && cachedThumb.Length > 0)
                        {
                            coverUrl = "http://127.0.0.1:25588/cover";
                        }

                        if (playback != null && playback.PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing)
                        {
                            isPaused = false;
                        }

                        if (timeline != null)
                        {
                            duration = (long)timeline.EndTime.TotalSeconds;
                            progress = (long)timeline.Position.TotalSeconds;
                            if (duration > 0)
                            {
                                progressPercent = (double)progress / (double)duration;
                            }
                        }
                    }
                }

                string json = string.Format(
                    "{{\"hasSong\":{0},\"isPaused\":{1},\"title\":{2},\"author\":{3},\"album\":{4},\"coverUrl\":{5},\"duration\":{6},\"progressSeconds\":{7},\"progressPercent\":{8}}}",
                    hasSong ? "true" : "false",
                    isPaused ? "true" : "false",
                    EscapeJson(title),
                    EscapeJson(author),
                    EscapeJson(album),
                    EscapeJson(coverUrl),
                    duration,
                    progress,
                    progressPercent.ToString("0.000", System.Globalization.CultureInfo.InvariantCulture)
                );

                byte[] buf = Encoding.UTF8.GetBytes(json);
                res.ContentType = "application/json";
                res.ContentLength64 = buf.Length;
                await res.OutputStream.WriteAsync(buf, 0, buf.Length);
                res.Close();
            }
            catch
            {
                try { context.Response.Close(); } catch { }
            }
        }

        static string EscapeJson(string s)
        {
            if (s == null) return "\"\"";
            return "\"" + s.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\
", " ").Replace("\r", "") + "\"";
        }
    }
}
