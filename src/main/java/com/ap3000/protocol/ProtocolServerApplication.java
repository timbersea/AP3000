package com.ap3000.protocol;

import com.ap3000.protocol.model.FskHostConfig;
import com.ap3000.protocol.server.FirmwareImage;
import com.ap3000.protocol.server.FirmwareProvider;
import com.ap3000.protocol.server.FskConfigProvider;
import com.ap3000.protocol.server.ProtocolServer;
import com.ap3000.protocol.server.ProtocolServerConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Command-line entry point.
 */
public final class ProtocolServerApplication {

    private static final Logger log = LoggerFactory.getLogger(ProtocolServerApplication.class);

    private ProtocolServerApplication() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options;
        try {
            options = parseOptions(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            printUsage();
            System.exit(2);
            return;
        }
        if (options.containsKey("--help") || options.containsKey("-h")) {
            printUsage();
            return;
        }

        int port = parseInt(options.getOrDefault("--port", String.valueOf(ProtocolServerConfig.DEFAULT_PORT)),
                "--port", 0, 0xFFFF);
        Path firmwarePath = options.containsKey("--firmware") ? Path.of(options.get("--firmware")) : null;

        Long frequencyValue = options.containsKey("--fsk-frequency")
                ? parseLong(options.get("--fsk-frequency"), "--fsk-frequency", 0, 0xFFFF) : null;
        List<Long> subDeviceIds = new ArrayList<>();
        if (options.containsKey("--fsk-sub-ids")) {
            String raw = options.get("--fsk-sub-ids");
            if (!raw.isBlank()) {
                for (String part : raw.split(",")) {
                    subDeviceIds.add(parseLong(part.trim(), "--fsk-sub-ids", 0, 0xFFFF_FFFFL));
                }
            }
        }
        if (frequencyValue == null && !subDeviceIds.isEmpty()) {
            throw new IllegalArgumentException("--fsk-sub-ids requires --fsk-frequency");
        }

        FirmwareProvider firmwareProvider = FirmwareProvider.empty();
        if (firmwarePath != null) {
            byte[] content = readFirmware(firmwarePath);
            FirmwareImage image = new FirmwareImage(firmwarePath.getFileName().toString(), content);
            firmwareProvider = FirmwareProvider.fixed(image);
            log.info("已加载固件 {}，共 {} 字节", firmwarePath, content.length);
        } else {
            log.info("未配置固件文件：0xFA/0xF9 不会下发固件包（0x15 仍会返回应答）");
        }

        FskConfigProvider fskConfigProvider = FskConfigProvider.empty();
        if (frequencyValue != null) {
            FskHostConfig fskConfig = new FskHostConfig(frequencyValue.intValue(), subDeviceIds);
            fskConfigProvider = FskConfigProvider.fixed(fskConfig);
            log.info("已配置 0x3A FSK 参数：频率 {}MHz，分机数 {}", frequencyValue, subDeviceIds.size());
        }

        ProtocolServerConfig config = ProtocolServerConfig.builder().port(port).build();
        ProtocolServer server = new ProtocolServer(config, firmwareProvider, fskConfigProvider);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "ap3000-shutdown"));
        server.start();
        log.info("服务器运行中（第三版主机协议 + 第二版设备协议），按 Ctrl+C 停止");
        server.awaitTermination();
    }

    private static Map<String, String> parseOptions(String[] args) {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            String argument = args[i];
            if (!argument.startsWith("--")) {
                if ("-h".equals(argument)) {
                    options.put("-h", "true");
                    continue;
                }
                throw new IllegalArgumentException("无法识别的参数: " + argument);
            }
            int equals = argument.indexOf('=');
            String key;
            String value;
            if (equals > 0) {
                key = argument.substring(0, equals);
                value = argument.substring(equals + 1);
            } else {
                key = argument;
                if ("--help".equals(key)) {
                    options.put(key, "true");
                    continue;
                }
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("参数缺少值: " + key);
                }
                value = args[++i];
            }
            switch (key) {
                case "--port", "--firmware", "--fsk-frequency", "--fsk-sub-ids" -> options.put(key, value);
                default -> throw new IllegalArgumentException("未知参数: " + key);
            }
        }
        return options;
    }

    private static byte[] readFirmware(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            throw new IOException("固件文件不存在或不是普通文件: " + path.toAbsolutePath());
        }
        byte[] content = Files.readAllBytes(path);
        if (content.length == 0) {
            throw new IOException("固件文件为空: " + path.toAbsolutePath());
        }
        return content;
    }

    private static int parseInt(String value, String name, int min, int max) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < min || parsed > max) {
                throw new IllegalArgumentException(name + " 必须在 " + min + ".." + max + " 之间");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " 不是有效整数: " + value);
        }
    }

    private static long parseLong(String value, String name, long min, long max) {
        try {
            long parsed = Long.parseLong(value);
            if (parsed < min || parsed > max) {
                throw new IllegalArgumentException(name + " 必须在 " + min + ".." + max + " 之间");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " 不是有效整数: " + value);
        }
    }

    private static void printUsage() {
        System.out.println("""
                AP3000 通信协议服务器（第二版设备协议 + 第三版主机协议）
                
                用法:
                  java -jar ap3000-protocol-server-1.0.0.jar [选项]
                
                选项:
                  --port <端口>               TCP 监听端口，默认 8888
                  --firmware <文件>           第三版 0xFA/0xF9 升级使用的固件文件
                  --fsk-frequency <MHz>       0x3B 请求时下发的 0x3A 主机频率
                  --fsk-sub-ids <id1,id2,...> 0x3A 携带的分机物理 ID（十进制）
                  --help                      显示本帮助
                
                主动控制指令通过 server.control() 返回的 DeviceControl API 接入。
                """);
    }
}
