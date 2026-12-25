package com.ap3000.protocol.command;

import java.util.Optional;

/**
 * Command codes described by the supplied third-edition and second-edition documents.
 */
public enum Command {
    HOST_POLL(0x00, "主机轮询子机（485 内部命令，不发给服务器）"),

    DEVICE_HEARTBEAT_01(0x01, "设备心跳包（第二版旧版）", true),
    CARD_SWIPE_02(0x02, "设备刷卡操作", true),
    SETTLEMENT_03(0x03, "结算消费信息上传", true),
    ORDER_CONFIRM_04(0x04, "充电端口订单确认", true),
    REQUEST_LEGACY_UPGRADE_05(0x05, "设备请求 F8 升级", true),
    POWER_HEARTBEAT_06(0x06, "端口充电时功率心跳包", true),
    SUB_DEVICE_TEST_09(0x09, "分机测试模式（不发给服务器）", true),
    SUB_DEVICE_SET_SERVER_ADDRESS_0A(0x0A, "分机设置主机模块服务器地址（不发给服务器）", true),

    HOST_HEARTBEAT(0x11, "主机状态心跳"),
    GET_SERVER_TIME(0x12, "主机获取服务器时间"),
    LEGACY_UPGRADE_REQUEST(0x15, "主机请求固件升级（老版本）"),
    HOST_STATUS_REPORT(0x17, "主机状态包上报"),

    DEVICE_REGISTER_20(0x20, "设备注册包", true),
    DEVICE_HEARTBEAT_21(0x21, "设备心跳包（第二版新版）", true),
    GET_SERVER_TIME_22(0x22, "设备获取服务器时间（第二版）", true),

    REBOOT_HOST(0x31, "重启主机"),
    REBOOT_COMM_MODULE(0x32, "重启通讯模块"),
    CLEAR_UPGRADE_DATA(0x33, "清空升级分机数据"),
    SET_NETWORK(0x34, "更改 IP 地址"),
    UPLOAD_SUB_DEVICE_VERSIONS(0x35, "上传分机版本号与设备类型"),
    SET_FSK_CONFIG(0x3A, "设置 FSK 主机参数及分机号"),
    REQUEST_FSK_CONFIG(0x3B, "请求服务器下发 FSK 主机参数"),

    CABINET_HEARTBEAT_41(0x41, "充电柜专有心跳包", true),
    ALARM_PUSH_42(0x42, "报警推送", true),
    CHARGE_COMPLETE_43(0x43, "充电完成通知但不结算", true),
    PORT_PUSH_44(0x44, "端口推送", true),

    CABINET_STOP_72(0x72, "充电柜停止充电但不开柜门", true),

    QUERY_DEVICE_STATUS_81(0x81, "查询设备联网状态", true),
    CHARGE_CONTROL_82(0x82, "服务器开始/停止充电", true),
    SET_RUNTIME_PARAMS_11_83(0x83, "设置运行参数 1.1", true),
    SET_RUNTIME_PARAMS_12_84(0x84, "设置运行参数 1.2", true),
    SET_MAX_CHARGE_85(0x85, "设置最大充电时长和最大充电功率", true),
    SET_CARD_PARAMS_86(0x86, "设置用户卡参数", true),
    RESET_DEVICE_87(0x87, "复位重启设备", true),
    CLEAR_MEMORY_88(0x88, "存储器清零", true),
    PLAY_VOICE_89(0x89, "播放语音（保留）", true),
    MODIFY_CHARGE_8A(0x8A, "修改充电时长/电量", true),
    READ_EEPROM_8B(0x8B, "读取 EEPROM", true),
    WRITE_EEPROM_8C(0x8C, "写入 EEPROM", true),
    SET_WORK_MODE_8D(0x8D, "设置设备工作模式", true),
    SET_QR_CODE_8E(0x8E, "修改二维码地址", true),
    SET_TC_MODE_8F(0x8F, "设置 TC 刷卡模式", true),
    QUERY_RUNTIME_PARAMS_11_90(0x90, "查询运行参数 1.1", true),
    QUERY_RUNTIME_PARAMS_12_91(0x91, "查询运行参数 1.2", true),
    QUERY_RUNTIME_PARAMS_2_92(0x92, "查询运行参数 2（正文未定义字段）", true),
    QUERY_CARD_PARAMS_93(0x93, "查询用户卡参数", true),
    QUERY_FREE_CHARGE_94(0x94, "查询免费充电参数（正文未定义字段）", true),
    TEMPORARY_QR_95(0x95, "临时二维码", true),
    LOCATE_DEVICE_96(0x96, "声光寻找设备", true),

    UPGRADE_SUB_DEVICE_E0(0xE0, "固件升级分机", true),
    UPGRADE_POWER_BOARD_E1(0xE1, "固件升级电源板", true),
    UPGRADE_HOST_E2(0xE2, "主机统一升级", true),

    UPGRADE_LEGACY_F8(0xF8, "设备固件升级（老版本 F8）", true),
    LEGACY_UPGRADE_DATA(0xF9, "主机固件升级（老版本数据包）"),
    UPGRADE(0xFA, "主机固件升级（新版本）");

    private final int code;
    private final String description;
    private final boolean secondEdition;

    Command(int code, String description) {
        this(code, description, false);
    }

    Command(int code, String description, boolean secondEdition) {
        this.code = code;
        this.description = description;
        this.secondEdition = secondEdition;
    }

    public static Optional<Command> fromCode(int code) {
        for (Command command : values()) {
            if (command.code == code) {
                return Optional.of(command);
            }
        }
        return Optional.empty();
    }

    public int code() {
        return code;
    }

    public String description() {
        return description;
    }

    public boolean secondEdition() {
        return secondEdition;
    }
}
