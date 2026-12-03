package com.example.customs;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 用系统自带 curl.exe 做外网请求（规避 Java TLS 指纹拦截），Windows 10 1803+ 自带。
 */
public final class CurlHttp {

    private CurlHttp() {}

    /**
     * @param proxyArg  curl --proxy 值；null=直连；""=用配置代理；其它=具体代理地址
     */
    public static String get(String url, int timeoutSeconds, String proxyArg, Map<String, String> headers) throws Exception {
        String last = "";
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) Thread.sleep(400L * attempt);
            last = getOnce(url, timeoutSeconds, proxyArg, headers);
            if (last != null && !last.isBlank()) return last;
        }
        return last;
    }

    private static String getOnce(String url, int timeoutSeconds, String proxyArg, Map<String, String> headers) throws Exception {
        ArrayList<String> cmd = new ArrayList<>();
        cmd.add("curl.exe");
        cmd.add("-s");
        cmd.add("-4");
        if (proxyArg == null) {
            cmd.add("--noproxy");
            cmd.add("*");
        } else if (!proxyArg.isEmpty()) {
            cmd.add("--proxy");
            cmd.add(proxyArg);
        }
        cmd.add("-m");
        cmd.add(String.valueOf(timeoutSeconds));
        cmd.add("-L");
        cmd.add("-A");
        cmd.add("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36");
        cmd.add("-H");
        cmd.add("Accept: application/json");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                cmd.add("-H");
                cmd.add(e.getKey() + ": " + e.getValue());
            }
        }
        cmd.add(url);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(false);
        Process p = pb.start();

        StringBuilder sb = new StringBuilder();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) sb.append(line).append('\n');
        }
        BufferedReader err = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8));
        String el;
        while ((el = err.readLine()) != null) { /* ignore */ }
        err.close();

        boolean done = p.waitFor(timeoutSeconds + 10, TimeUnit.SECONDS);
        if (!done) {
            p.destroyForcibly();
            throw new IllegalStateException("curl 请求超时");
        }
        return sb.toString();
    }
}