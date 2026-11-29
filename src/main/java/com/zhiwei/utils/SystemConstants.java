package com.zhiwei.utils;

public class SystemConstants {
    // 上传落盘到前端 public/imgs（Vite dev 直接伺服）；createNewFileName 已含 /blogs/{d1}/{d2}/ 前缀，此处取 imgs 根
    public static final String IMAGE_UPLOAD_DIR = "D:/projects/ZhiWei/frontend/public/imgs/";
    public static final String USER_NICK_NAME_PREFIX = "user_";
    public static final int DEFAULT_PAGE_SIZE = 5;
    public static final int MAX_PAGE_SIZE = 10;
}
