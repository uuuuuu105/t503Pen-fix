package com.penfix.module;

import java.io.File;

/** 一个模块的元信息，来自 module.json 或仓库 index.json。 */
public final class ModuleInfo {

    public String id = "";
    public String name = "";
    public String entry = "";
    /** jar 文件名，例如 notes-2.jar */
    public String file = "";
    public int version = 1;
    public long size = 0;
    public String sha256 = "";
    /** 远端下载地址（本地安装为空） */
    public String url = "";
    /** 加密包（可选）：file/size/sha256/min_host，老宿主忽略 */
    public String encFile = "";
    public String encUrl = "";
    public long encSize = 0;
    public String encSha256 = "";
    public String encMinHost = "";

    /** 已安装时的本地 jar */
    public File jar;

    public String label() {
        return name == null || name.length() == 0 ? id : name;
    }
}
