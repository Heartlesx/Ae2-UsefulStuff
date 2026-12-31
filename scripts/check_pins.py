#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""AE2US 1.20.1 物品置顶（Pin）成品 jar 自检脚本。

只使用 Python 标准库（zipfile 等）和 JDK 的 javap，不修改任何文件、不执行构建。

检查项：
1. 成品 jar 包含全部 Pin 类，且 PinStore / PinUi 公共契约方法签名齐全。
2. ae2us.mixins.json 通过 MANIFEST 的 MixinConfigs 注册；PinRepoMixin 与
   PinMEStorageScreenMixin 注册在 client 列表，配置中所有 mixin 类都存在于成品 jar；
   0.0.3fix2 及以后还要求 PinEncodingToolbarMixin 注册在 client 列表。
3. 两个 Pin mixin 的 @Mixin 目标类、@Inject 注入点、@Shadow 成员都真实存在于
   传入的 AE2 15.4.12 生产 jar。Minecraft 方法名应已在成品 jar 中写成生产 SRG 名，
   或通过成品 jar 自带的 refmap 解析；脚本优先读取成品 jar 内的 *.refmap.json。
4. EMI 仅为 compileOnly：成品 jar 没有打包 dev/emi 类或嵌套 emi jar，mods.toml
   未声明 modId="emi" 依赖；EmiPinPlugin 带 @EmiEntrypoint 且实现 EmiPlugin。
5. 仅成品版本为 dev5 及以后时执行新增检查：成品 jar 包含 PinConfirm.class
   且其字节码引用 AE2 面板纹理（BackgroundGenerator 或 AE2 textures/guis 资源）；
   PinUi 引用 Forge RenderTooltipEvent$GatherComponents 与
   ScreenEvent$Render$Post。dev4 及更早版本跳过这些新增检查，原有检查不变。
6. 仅成品版本为 dev6 及以后时执行 dev6 新增检查：成品 jar 包含 PinCells.class，
   且 PinUi 字节码调用 PinCells.draw。dev5 及更早版本跳过该检查，原有检查不变。
7. 版本 0.0.3fix1、0.0.3fix2、0.0.3fix3 等修复版按 dev7 级别处理，仍执行 dev5、
   dev6 全部检查；成品为 0.0.3fix1 及以后时额外检查 PinMEStorageScreenMixin 带
   @ModifyArg 注入 drawBG 中的 Repo.hasPinnedRow() -> Blitter.dest(II) 调用，
   且引用 PinUi.rows()。版本 0.0.3fix2 的偏移条件同时保留编码终端。
8. 仅成品版本为 0.0.3fix2 及以后时额外检查编码终端置顶按钮：成品 jar 包含
   PinEncodingToolbarMixin 并注册在 ae2us.mixins.json 的 client 列表；其 @Mixin
   目标为 AEBaseScreen，@Inject 方法为 m_7856_、@At 为 INVOKE 且带 Shift.BEFORE，
   目标为 WidgetContainer.populateScreen(Consumer, Rect2i, AEBaseScreen)，注入方法
   引用 PatternEncodingTermScreen 且调用 PinButton.install，本身不直接调用
   addToLeftToolbar 或 populateScreen；并对照 AE2 15.4.12 生产 jar 验证
   AEBaseScreen.m_7856_ 字节码中实际存在 WidgetContainer.populateScreen 调用，
   且该方法声明在 AEBaseScreen 的继承链中。0.0.3fix1 及更早版本跳过该检查。
9. 仅成品版本为 0.0.3fix3 及以后时额外检查清空确认弹窗的模态提示抑制：
   PinModalMixin 存在于成品 jar 并注册在 ae2us.mixins.json 的 client 列表，
   @Mixin 目标为 AEBaseScreen；成品含两处指向 m_88315_ 的 @ModifyVariable
   （argsOnly=true，ordinal 0/1，注入方法引用 PinUi.isActiveDialog 并返回
   -10000）和一处指向 renderTooltips 的 @Inject（@At 为 HEAD、cancellable=true，
   注入方法引用 PinUi.isActiveDialog 并调用 CallbackInfo.cancel()）；PinUi.draw
   字节码按生产混淆名引用手持物品判断（LocalPlayer.f_36096_、
   AbstractContainerMenu.m_142621_、ItemStack.m_41619_）并位于自绘
   renderComponentTooltip 调用之前；并对照 AE2 15.4.12 生产 jar 验证
   AEBaseScreen 显式声明 m_88315_(GuiGraphics,int,int,float) 与
   renderTooltips(GuiGraphics,int,int)，且 m_88315_ 字节码调用 renderTooltips。
   0.0.3fix2 及更早版本跳过该检查。

用法（在工程根目录执行）：
    python scripts/check_pins.py <ae2us成品jar> <ae2-15.4.12.jar>

示例（PowerShell，使用 Java 17 的 javap）：
    python scripts/check_pins.py "mods输出/ae2us-0.0.3fix3-forge-1.20.1.jar" "path/to/appliedenergistics2-forge-15.4.12.jar"

可选参数：
    --javap <javap路径>   显式指定 javap（默认依次尝试 JAVA_HOME/bin/javap 与 PATH）
"""

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

AE2_VERSION = "15.4.12"
MIXIN_CONFIG = "ae2us.mixins.json"
MIXIN_PACKAGE = "com.extrarawstyle.ae2us.mixin"

PIN_CLIENT_CLASSES = (
    "com.extrarawstyle.ae2us.client.pin.PinStore",
    "com.extrarawstyle.ae2us.client.pin.PinUi",
    "com.extrarawstyle.ae2us.client.pin.PinHost",
    "com.extrarawstyle.ae2us.client.pin.EmiPinPlugin",
)

PIN_MIXIN_CLASSES = (
    "com.extrarawstyle.ae2us.mixin.PinRepoMixin",
    "com.extrarawstyle.ae2us.mixin.PinMEStorageScreenMixin",
)

PIN_SHORT_NAMES = ("PinRepoMixin", "PinMEStorageScreenMixin")

# 0.0.3fix2 新增：编码终端图钉按钮混入。旧版 jar 不含此类，按版本跳过。
ENCODING_MIXIN_CLASS = "com.extrarawstyle.ae2us.mixin.PinEncodingToolbarMixin"
ENCODING_MIXIN_SHORT = "PinEncodingToolbarMixin"
ENCODING_TARGET = "appeng.client.gui.AEBaseScreen"
ENCODING_POPULATE_SIGNATURE = (
    "Lappeng/client/gui/WidgetContainer;populateScreen("
    "Ljava/util/function/Consumer;Lnet/minecraft/client/renderer/Rect2i;"
    "Lappeng/client/gui/AEBaseScreen;)V"
)

# 0.0.3fix3 新增：清空确认弹窗模态混入。旧版 jar 不含此类，按版本跳过。
MODAL_MIXIN_CLASS = "com.extrarawstyle.ae2us.mixin.PinModalMixin"
MODAL_MIXIN_SHORT = "PinModalMixin"
MODAL_TARGET = "appeng.client.gui.AEBaseScreen"
MODAL_RENDER_SIGNATURE = "public void m_88315_(net.minecraft.client.gui.GuiGraphics, int, int, float)"
MODAL_RENDER_TOOLTIPS_SIGNATURE = "private void renderTooltips(net.minecraft.client.gui.GuiGraphics, int, int)"
# PinUi.draw 中手持物品跳过自绘提示的生产混淆名（本地名会被混淆，按生产 SRG 检查）。
CARRIED_ITEM_MARKERS = (
    "net/minecraft/client/player/LocalPlayer.f_36096_",
    "net/minecraft/world/inventory/AbstractContainerMenu.m_142621_",
    "net/minecraft/world/item/ItemStack.m_41619_",
)

EXPECTED_TARGETS = {
    "com.extrarawstyle.ae2us.mixin.PinRepoMixin": "appeng.client.gui.me.common.Repo",
    "com.extrarawstyle.ae2us.mixin.PinMEStorageScreenMixin": "appeng.client.gui.me.common.MEStorageScreen",
}

# javap -p 输出归一化后应与这些签名完全一致。
CONTRACTS = {
    "com.extrarawstyle.ae2us.client.pin.PinStore": (
        "public static void open()",
        "public static int rows()",
        "public static void rows(int)",
        "public static appeng.api.stacks.AEItemKey get(int)",
        "public static int indexOf(appeng.api.stacks.AEItemKey)",
        "public static void set(int, appeng.api.stacks.AEItemKey)",
        "public static void clear()",
    ),
    "com.extrarawstyle.ae2us.client.pin.PinUi": (
        "public static boolean drop(net.minecraft.client.gui.screens.Screen, int, int, net.minecraft.world.item.ItemStack)",
    ),
}

# 仅用于失败时给出排查提示；是否真的采用仍需成品 jar 自己写成 SRG 名或带 refmap。
KNOWN_SRG_HINTS = {
    "init": "m_7856_",
    "mouseClicked": "m_6375_",
    "renderSlot": "m_280092_",
}


class Report:
    def __init__(self):
        self.failures = 0
        self.warnings = 0

    def ok(self, message):
        print(f"[OK]   {message}")

    def fail(self, message):
        self.failures += 1
        print(f"[FAIL] {message}")

    def warn(self, message):
        self.warnings += 1
        print(f"[WARN] {message}")

    def info(self, message):
        print(f"[INFO] {message}")


class JavapError(RuntimeError):
    pass


def resolve_javap(explicit):
    candidates = []
    if explicit:
        candidates.append(explicit)
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidates.append(os.path.join(java_home, "bin", "javap.exe"))
        candidates.append(os.path.join(java_home, "bin", "javap"))
    found = shutil.which("javap")
    if found:
        candidates.append(found)
    for candidate in candidates:
        if os.path.isfile(candidate):
            return candidate
    return None


class JavapTool:
    def __init__(self, binary):
        self.binary = binary
        self._cache = {}

    def text(self, jar_path, class_name, verbose=False):
        key = (os.path.abspath(str(jar_path)), class_name, verbose)
        if key in self._cache:
            cached = self._cache[key]
            if isinstance(cached, Exception):
                raise cached
            return cached
        cmd = [self.binary, "-p"]
        if verbose:
            cmd.append("-v")
        cmd += ["-classpath", os.path.abspath(str(jar_path)), class_name]
        try:
            proc = subprocess.run(
                cmd,
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                encoding="utf-8",
                errors="replace",
            )
            out = proc.stdout or ""
            if proc.returncode != 0 or re.search(r"(?m)^Error:", out) or not out.strip():
                raise JavapError(
                    "javap 执行失败 (exit %s): %s\n%s"
                    % (proc.returncode, " ".join(cmd), out.strip()[:1200])
                )
        except OSError as exc:
            err = JavapError(f"无法执行 javap: {self.binary} ({exc})")
            self._cache[key] = err
            raise err
        except JavapError as exc:
            self._cache[key] = exc
            raise
        self._cache[key] = out
        return out


def open_zip(path, label, report):
    try:
        return zipfile.ZipFile(path)
    except (OSError, zipfile.BadZipFile) as exc:
        report.fail(f"{label} 不是可读取的 jar/zip: {path} ({exc})")
        return None


def read_zip_text(zf, name):
    try:
        return zf.read(name).decode("utf-8", errors="replace")
    except KeyError:
        return None


def parse_manifest(text):
    attrs = {}
    last_key = None
    for line in text.splitlines():
        if not line.strip():
            continue
        if line.startswith(" ") and last_key:
            attrs[last_key] += line[1:]
        elif ":" in line:
            key, value = line.split(":", 1)
            last_key = key.strip()
            attrs[last_key] = value.strip()
    return attrs


def find_mod_version(toml_text):
    mod_block = re.search(r"(?ms)^\s*\[\[mods\]\](.*?)(?=^\s*\[\[|\Z)", toml_text)
    block = mod_block.group(1) if mod_block else toml_text
    match = re.search(r'(?m)^\s*version\s*=\s*"([^"]+)"', block)
    if match:
        return match.group(1)
    match = re.search(r'(?m)^\s*version\s*=\s*"([^"]+)"', toml_text)
    return match.group(1) if match else None


def declared_method_signatures(plain_text):
    signatures = set()
    for line in plain_text.splitlines():
        if not line.startswith("  ") or line.startswith("    "):
            continue
        text = line.strip()
        if not text.endswith(";") or "(" not in text:
            continue
        text = text[:-1].strip()
        signatures.add(re.sub(r"\s+", " ", text))
    return signatures


def strip_generics(text):
    out = []
    depth = 0
    for ch in text:
        if ch == "<":
            depth += 1
        elif ch == ">":
            if depth > 0:
                depth -= 1
        elif depth == 0:
            out.append(ch)
    return "".join(out)


def parse_class_info(plain_text):
    lines = plain_text.splitlines()
    header_line = ""
    for line in lines:
        if not line.startswith(" ") and re.search(r"\b(class|interface|enum|record)\b", line):
            header_line = strip_generics(line)
            break
    superclass = None
    match = re.search(r"\bextends\s+([\w.$]+)", header_line)
    if match:
        superclass = match.group(1)
    methods = {}
    fields = set()
    for line in lines:
        if not line.startswith("  ") or line.startswith("    "):
            continue
        text = line.strip()
        if not text.endswith(";"):
            continue
        text = text[:-1].strip()
        if "(" in text:
            before = text.split("(", 1)[0]
            name_match = re.search(r"([\w$]+)\s*$", before)
            if name_match:
                name = name_match.group(1)
                methods.setdefault(name, set()).add(re.sub(r"\s+", " ", text))
        else:
            name_match = re.search(r"([\w$]+)\s*$", text)
            if name_match:
                fields.add(name_match.group(1))
    return {"superclass": superclass, "methods": methods, "fields": fields}


class Ae2JarIndex:
    def __init__(self, jar_path, javap):
        self.jar_path = str(jar_path)
        self.javap = javap
        with zipfile.ZipFile(self.jar_path) as zf:
            self.entries = set(zf.namelist())
        self._info_cache = {}

    def has_class(self, class_name):
        return class_name.replace(".", "/") + ".class" in self.entries

    def info(self, class_name):
        if class_name in self._info_cache:
            return self._info_cache[class_name]
        if not self.has_class(class_name):
            self._info_cache[class_name] = None
            return None
        try:
            plain = self.javap.text(self.jar_path, class_name, verbose=False)
        except JavapError:
            self._info_cache[class_name] = None
            return None
        info = parse_class_info(plain)
        self._info_cache[class_name] = info
        return info

    def member_status(self, class_name, member_name, kind):
        """返回 (found, declared_in, boundary)；boundary 为继承链遇到的非 AE2 类。"""
        current = class_name
        seen = set()
        boundary = None
        while current and current not in seen:
            seen.add(current)
            if not self.has_class(current):
                boundary = current
                break
            info = self.info(current)
            if info is None:
                break
            if kind == "method":
                if member_name in info["methods"]:
                    return True, current, None
            else:
                if member_name in info["fields"]:
                    return True, current, None
            current = info["superclass"]
        return False, None, boundary


def balanced_parens(text, open_index):
    if open_index >= len(text) or text[open_index] != "(":
        return None
    depth = 0
    in_string = False
    escaped = False
    for index in range(open_index, len(text)):
        ch = text[index]
        if in_string:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return text[open_index + 1:index]
    return None


def annotation_arguments(text, annotation_name):
    """提取 javap -v 文本里 annotation_name(...) 的括号参数（忽略字符串内的括号）。"""
    results = []
    needle = annotation_name + "("
    pos = 0
    while True:
        index = text.find(needle, pos)
        if index < 0:
            break
        args = balanced_parens(text, index + len(annotation_name))
        if args is not None:
            results.append(args)
        pos = index + len(needle)
    return results


def parse_verbose_members(verbose_text):
    members = []
    in_body = False
    current = None
    for line in verbose_text.splitlines():
        if not in_body:
            if line.strip() == "{":
                in_body = True
            continue
        if line.startswith("  ") and not line.startswith("    "):
            decl = line.strip()
            if decl.endswith(";") and (("(" in decl) or re.search(r"[\w$]+\s*;\s*$", decl)):
                if "(" in decl:
                    before = decl[:decl.index("(")].strip()
                    name_match = re.search(r"([\w$]+)$", before)
                    name = name_match.group(1) if name_match else before
                    kind = "method"
                else:
                    name_match = re.search(r"([\w$]+)\s*;\s*$", decl)
                    if not name_match:
                        continue
                    name = name_match.group(1)
                    kind = "field"
                current = {"name": name, "kind": kind, "decl": decl, "lines": []}
                members.append(current)
                continue
        if current is not None:
            current["lines"].append(line)
    return members


def mixin_target_classes(verbose_text):
    targets = []
    for args in annotation_arguments(verbose_text, "org.spongepowered.asm.mixin.Mixin"):
        for internal in re.findall(r"L([\w/$]+);", args):
            name = internal.replace("/", ".")
            if name not in targets:
                targets.append(name)
        if not targets:
            match = re.search(r"value\s*=\s*\[?\s*(?:class\s+)?([\w.$]+)", args)
            if match and match.group(1) != "class":
                targets.append(match.group(1))
    return targets


def inject_method_selectors(args):
    match = re.search(r"\bmethod\s*=\s*\[([^\]]*)\]", args, re.S)
    if match:
        return re.findall(r'"((?:[^"\\]|\\.)*)"', match.group(1))
    match = re.search(r'\bmethod\s*=\s*"((?:[^"\\]|\\.)*)"', args, re.S)
    if match:
        return [match.group(1)]
    return []


def inject_at_values(args):
    values = []
    for at_args in annotation_arguments(args, "org.spongepowered.asm.mixin.injection.At"):
        match = re.search(r'\bvalue\s*=\s*"([^"]+)"', at_args)
        if match:
            values.append(match.group(1))
    return values


def method_code_text(member_lines):
    """取成员 javap -v 文本中 Code: 之后的字节码指令行，供检查实际调用。"""
    code_lines = []
    in_code = False
    for line in member_lines:
        stripped = line.strip()
        if stripped == "Code:":
            in_code = True
            continue
        if in_code:
            if stripped.endswith(":") and not re.match(r"^\d+:", stripped):
                # 遇到 LineNumberTable: / LocalVariableTable: 等下一个表
                if stripped in ("LineNumberTable:", "LocalVariableTable:",
                                "LocalVariableTypeTable:", "StackMapTable:"):
                    break
            if stripped in ("LineNumberTable:", "LocalVariableTable:",
                            "LocalVariableTypeTable:", "StackMapTable:"):
                break
            code_lines.append(line)
    return "\n".join(code_lines)


def inject_selectors_contain(args_text, method_name):
    selectors = inject_method_selectors(args_text)
    if not selectors:
        # javap 也可能写成 method="m_7856_" 或 method=[s#N]
        return method_name in args_text
    return any(selector_method_name(re.sub(r"\(.*$", "", s.strip())) == method_name for s in selectors)


def load_refmaps(zf, config):
    names = set(n for n in zf.namelist() if n.endswith(".refmap.json"))
    if isinstance(config, dict) and isinstance(config.get("refmap"), str):
        names.add(config["refmap"])
    merged = {}
    loaded = []
    for name in sorted(names):
        try:
            data = json.loads(zf.read(name).decode("utf-8", errors="replace"))
        except Exception:
            continue
        mappings = data.get("mappings") if isinstance(data, dict) else None
        if not isinstance(mappings, dict):
            continue
        for class_name, members in mappings.items():
            if not isinstance(members, dict):
                continue
            key = class_name.replace(".", "/")
            merged.setdefault(key, {}).update(members)
        loaded.append(name)
    return merged, loaded


def apply_refmap(refmap, mixin_class, selector):
    if not refmap:
        return selector
    class_map = refmap.get(mixin_class.replace(".", "/"))
    if not isinstance(class_map, dict):
        return selector
    if isinstance(class_map.get(selector), str):
        return class_map[selector]
    base = selector.split("(", 1)[0]
    if isinstance(class_map.get(base), str):
        return class_map[base]
    for key, value in class_map.items():
        if isinstance(key, str) and isinstance(value, str) and key.split("(", 1)[0] == base:
            return value
    return selector


def selector_method_name(selector):
    name = selector.split("(", 1)[0].strip()
    if "/" in name:
        name = name.rsplit("/", 1)[-1]
    if "." in name:
        name = name.rsplit(".", 1)[-1]
    return name


def check_pin_contracts(product_zf, product_path, javap, report):
    product_names = set(product_zf.namelist())
    for class_name in PIN_CLIENT_CLASSES + PIN_MIXIN_CLASSES:
        entry = class_name.replace(".", "/") + ".class"
        if entry in product_names:
            report.ok(f"成品 jar 包含类 {class_name}")
        else:
            report.fail(f"成品 jar 缺少类 {class_name} ({entry})")
    known_entries = {c.replace(".", "/") + ".class" for c in PIN_CLIENT_CLASSES + PIN_MIXIN_CLASSES}
    extras = sorted(
        name
        for name in product_names
        if name.startswith("com/extrarawstyle/ae2us/client/pin/")
        and name.endswith(".class")
        and name not in known_entries
    )
    if extras:
        report.info("client.pin 包内其他类: " + ", ".join(extras))

    for class_name, expected_methods in CONTRACTS.items():
        entry = class_name.replace(".", "/") + ".class"
        if entry not in product_names:
            continue
        try:
            plain = javap.text(product_path, class_name, verbose=False)
        except JavapError as exc:
            report.fail(f"无法用 javap 检查 {class_name}: {exc}")
            continue
        actual = declared_method_signatures(plain)
        missing = [sig for sig in expected_methods if sig not in actual]
        if missing:
            for sig in missing:
                report.fail(f"公共契约缺失: {class_name.rsplit('.', 1)[-1]}.{sig}")
        else:
            report.ok(f"{class_name.rsplit('.', 1)[-1]} 公共契约齐全（{len(expected_methods)} 个方法）")

    plugin_class = "com.extrarawstyle.ae2us.client.pin.EmiPinPlugin"
    plugin_entry = plugin_class.replace(".", "/") + ".class"
    if plugin_entry in product_names:
        try:
            plain = javap.text(product_path, plugin_class, verbose=False)
            verbose = javap.text(product_path, plugin_class, verbose=True)
            if "dev.emi.emi.api.EmiPlugin" in plain:
                report.ok("EmiPinPlugin 实现 dev.emi.emi.api.EmiPlugin")
            else:
                report.fail("EmiPinPlugin 未实现 dev.emi.emi.api.EmiPlugin")
            if "dev.emi.emi.api.EmiEntrypoint" in verbose:
                report.ok("EmiPinPlugin 带 @EmiEntrypoint 注解")
            else:
                report.fail("EmiPinPlugin 缺少 @EmiEntrypoint 注解")
        except JavapError as exc:
            report.fail(f"无法用 javap 检查 EmiPinPlugin: {exc}")


def check_mixin_registration(product_zf, product_names, report, require_encoding=False,
                             require_modal=False):
    manifest_text = read_zip_text(product_zf, "META-INF/MANIFEST.MF")
    manifest = parse_manifest(manifest_text) if manifest_text else {}
    configs_attr = manifest.get("MixinConfigs", "")
    config_names = [c.strip() for c in re.split(r"[,\s]+", configs_attr) if c.strip()]
    if MIXIN_CONFIG in config_names:
        report.ok(f"MANIFEST MixinConfigs 已注册 {MIXIN_CONFIG}")
    else:
        report.fail(f"MANIFEST MixinConfigs 未包含 {MIXIN_CONFIG}（实际: {configs_attr!r}）")

    config_text = read_zip_text(product_zf, MIXIN_CONFIG)
    if config_text is None:
        report.fail(f"成品 jar 缺少 {MIXIN_CONFIG}")
        return None
    try:
        config = json.loads(config_text)
    except json.JSONDecodeError as exc:
        report.fail(f"{MIXIN_CONFIG} JSON 解析失败: {exc}")
        return None

    package = config.get("package", "")
    if package == MIXIN_PACKAGE:
        report.ok(f"{MIXIN_CONFIG} package = {package}")
    else:
        report.fail(f"{MIXIN_CONFIG} package 应为 {MIXIN_PACKAGE}，实际为 {package!r}")

    client_entries = [str(e) for e in config.get("client", [])] if isinstance(config.get("client"), list) else []
    any_entries = []
    missing_classes = []
    for section in ("mixins", "client", "server"):
        entries = config.get(section, [])
        if not isinstance(entries, list):
            continue
        for entry in entries:
            entry = str(entry)
            any_entries.append(entry)
            fqcn = f"{package}.{entry}" if package else entry
            entry_path = fqcn.replace(".", "/") + ".class"
            if entry_path not in product_names:
                missing_classes.append((section, entry, entry_path))
    for section, entry, entry_path in missing_classes:
        report.fail(f"{MIXIN_CONFIG} 的 {section} 条目缺少类文件: {entry} ({entry_path})")
    if any_entries and not missing_classes:
        report.ok(f"{MIXIN_CONFIG} 全部 {len(any_entries)} 个 mixin 类文件存在")

    for short_name in PIN_SHORT_NAMES:
        if short_name in client_entries:
            report.ok(f"Pin mixin 已注册到 client 列表: {short_name}")
        elif short_name in any_entries:
            report.fail(f"Pin mixin {short_name} 未注册在 client 列表（当前在 mixins/server，位置不对）")
        else:
            report.fail(f"Pin mixin 未注册到 {MIXIN_CONFIG}: {short_name}")
    if require_encoding:
        if ENCODING_MIXIN_SHORT in client_entries:
            report.ok(f"Pin mixin 已注册到 client 列表: {ENCODING_MIXIN_SHORT}")
        elif ENCODING_MIXIN_SHORT in any_entries:
            report.fail(
                f"Pin mixin {ENCODING_MIXIN_SHORT} 未注册在 client 列表（当前在 mixins/server，位置不对）"
            )
        else:
            report.fail(f"Pin mixin 未注册到 {MIXIN_CONFIG}: {ENCODING_MIXIN_SHORT}")
    if require_modal:
        if MODAL_MIXIN_SHORT in client_entries:
            report.ok(f"Pin mixin 已注册到 client 列表: {MODAL_MIXIN_SHORT}")
        elif MODAL_MIXIN_SHORT in any_entries:
            report.fail(
                f"Pin mixin {MODAL_MIXIN_SHORT} 未注册在 client 列表（当前在 mixins/server，位置不对）"
            )
        else:
            report.fail(f"Pin mixin 未注册到 {MIXIN_CONFIG}: {MODAL_MIXIN_SHORT}")
    return config


def check_mixin_injections(product_path, product_names, config, ae2_index, refmap, javap, report):
    for mixin_class in PIN_MIXIN_CLASSES:
        short_name = mixin_class.rsplit(".", 1)[-1]
        entry = mixin_class.replace(".", "/") + ".class"
        if entry not in product_names:
            continue
        try:
            verbose = javap.text(product_path, mixin_class, verbose=True)
        except JavapError as exc:
            report.fail(f"无法反汇编 {mixin_class}: {exc}")
            continue
        targets = mixin_target_classes(verbose)
        if not targets:
            report.fail(f"{short_name}: 未解析到 @Mixin 目标类注解")
            continue
        target = targets[0]
        expected = EXPECTED_TARGETS.get(mixin_class)
        if expected and target != expected:
            report.fail(f"{short_name}: @Mixin 目标为 {target}，预期 {expected}")
        if not ae2_index.has_class(target):
            report.fail(f"{short_name}: @Mixin 目标类不存在于 AE2 jar: {target}")
            continue
        report.ok(f"{short_name} @Mixin 目标类存在于 AE2 jar: {target}")

        members = parse_verbose_members(verbose)
        injection_count = 0
        for member in members:
            block_text = "\n".join(member["lines"])
            for args in annotation_arguments(block_text, "org.spongepowered.asm.mixin.injection.Inject"):
                selectors = inject_method_selectors(args)
                at_values = inject_at_values(args)
                if not selectors:
                    report.fail(f"{short_name}.{member['name']}: @Inject 未解析到 method 目标")
                    continue
                if not at_values:
                    report.fail(f"{short_name}.{member['name']}: @Inject 未解析到 @At 注入点")
                at_text = ",".join(at_values) if at_values else "?"
                for selector in selectors:
                    injection_count += 1
                    mapped = apply_refmap(refmap, mixin_class, selector)
                    method_name = selector_method_name(mapped)
                    prefix = f"{short_name}.{member['name']} @Inject {selector} @ {at_text}"
                    if mapped != selector:
                        prefix += f" (refmap -> {mapped})"
                    found, declared_in, boundary = ae2_index.member_status(target, method_name, "method")
                    if found:
                        report.ok(f"{prefix} => {declared_in}.{method_name} 存在")
                    else:
                        message = f"{prefix} => AE2 生产 jar 中不存在方法 {method_name!r}"
                        hint = KNOWN_SRG_HINTS.get(method_name)
                        if hint and ae2_index.member_status(target, hint, "method")[0]:
                            message += f"（提示: 生产 SRG 名可能为 {hint}）"
                        if boundary:
                            message += f"（继承链止于非 AE2 类 {boundary}，无法继续验证）"
                        report.fail(message)

            if "org.spongepowered.asm.mixin.Shadow" in block_text:
                kind = member["kind"]
                name = member["name"]
                found, declared_in, boundary = ae2_index.member_status(target, name, kind)
                label = "方法" if kind == "method" else "字段"
                if found:
                    report.ok(f"{short_name}.{name} @Shadow {label} 存在: {declared_in}")
                else:
                    message = f"{short_name}.{name} @Shadow {label} 在 AE2 jar 的 {target} 继承链中不存在"
                    if boundary:
                        message += f"（继承链止于非 AE2 类 {boundary}；Minecraft 成员需生产 SRG 名或 refmap）"
                    report.fail(message)

        if injection_count == 0:
            report.fail(f"{short_name}: 未解析到任何 @Inject 注入点")
        else:
            report.info(f"{short_name}: 已解析 {injection_count} 个 @Inject 注入点")


def check_emi_not_bundled(product_zf, product_names, report):
    emi_classes = sorted(
        name for name in product_names if name.startswith("dev/emi/") or "/dev/emi/" in name
    )
    if emi_classes:
        preview = ", ".join(emi_classes[:5])
        report.fail(f"成品 jar 打包了 EMI 类（应为 compileOnly）: {preview} 等 {len(emi_classes)} 项")
    else:
        report.ok("成品 jar 未打包 dev/emi 类（EMI 为 compileOnly）")

    nested_jars = sorted(name for name in product_names if name.lower().endswith(".jar"))
    emi_nested = [name for name in nested_jars if "emi" in name.rsplit("/", 1)[-1].lower()]
    if emi_nested:
        report.fail("成品 jar 内含嵌套 EMI jar: " + ", ".join(emi_nested))
    elif nested_jars:
        report.warn("成品 jar 内含其他嵌套 jar: " + ", ".join(nested_jars))
    else:
        report.ok("成品 jar 没有嵌套 jar")

    product_toml = read_zip_text(product_zf, "META-INF/mods.toml")
    if product_toml is None:
        report.fail("成品 jar 缺少 META-INF/mods.toml")
    elif re.search(r'modId\s*=\s*"emi"', product_toml):
        report.fail('成品 mods.toml 声明了 modId="emi" 依赖；EMI 应为可选，不应写入依赖')
    else:
        report.ok("成品 mods.toml 未声明 EMI 依赖")


def read_manifest_version(product_zf):
    manifest_text = read_zip_text(product_zf, "META-INF/MANIFEST.MF")
    if not manifest_text:
        return None
    return parse_manifest(manifest_text).get("Implementation-Version")


def fix1_version_number(version):
    """返回 0.0.3fixN 的 N；非该类版本返回 None。"""
    if not version:
        return None
    match = re.search(r"(?i)0\.0\.3fix(\d+)", str(version))
    if match:
        return int(match.group(1))
    return None


def dev_version_number(version):
    """返回 dev 版本号；非 dev 版本返回 None。

    0.0.3fix1 是 dev7 之后的修复版，等价按 dev7 级别处理，确保仍执行
    dev5、dev6 全部检查。
    """
    if fix1_version_number(version) is not None:
        return 7
    if not version:
        return None
    match = re.search(r"(?i)dev(?:elopment)?\.?[-_ ]?(\d+)", str(version))
    if match:
        return int(match.group(1))
    match = re.search(r"(?i)(\d+)[.\-_]dev", str(version))
    if match:
        return int(match.group(1))
    return None


def check_dev5_pin_features(product_zf, product_path, javap, report):
    pin_confirm = "com.extrarawstyle.ae2us.client.pin.PinConfirm"
    confirm_entry = pin_confirm.replace(".", "/") + ".class"
    product_names = set(product_zf.namelist())
    if confirm_entry not in product_names:
        report.fail(f"dev5 成品 jar 缺少类 {pin_confirm} ({confirm_entry})")
    else:
        report.ok(f"dev5 成品 jar 包含类 {pin_confirm}")
        try:
            confirm_raw = product_zf.read(confirm_entry)
            confirm_verbose = javap.text(product_path, pin_confirm, verbose=True)
            confirm_text = "\n".join((confirm_raw.decode("latin-1", errors="replace"),
                                      confirm_verbose))
            texture_markers = (
                ("BackgroundGenerator", b"appeng/client/gui/style/BackgroundGenerator",
                 "appeng.client.gui.style.BackgroundGenerator"),
                ("AE2 textures/guis", b"textures/guis/", "textures/guis/"),
            )
            matched = []
            for label, raw_marker, text_marker in texture_markers:
                if raw_marker in confirm_raw or text_marker in confirm_text:
                    matched.append(label)
            if matched:
                report.ok("PinConfirm 引用 AE2 面板纹理: " + " / ".join(matched))
            else:
                report.fail(
                    "dev5 PinConfirm 未引用 AE2 面板纹理"
                    "（需包含 BackgroundGenerator 或 AE2 textures/guis 资源）"
                )
        except (OSError, JavapError) as exc:
            report.fail(f"无法检查 PinConfirm 的 AE2 纹理引用: {exc}")

    pin_ui = "com.extrarawstyle.ae2us.client.pin.PinUi"
    ui_entry = pin_ui.replace(".", "/") + ".class"
    if ui_entry not in product_names:
        report.fail(f"dev5 成品 jar 缺少类 {pin_ui} ({ui_entry})")
    else:
        try:
            ui_raw = product_zf.read(ui_entry)
            ui_verbose = javap.text(product_path, pin_ui, verbose=True)
            ui_refs = {"raw": ui_raw, "text": ui_verbose}
            gather_ok = (
                b"RenderTooltipEvent$GatherComponents" in ui_refs["raw"]
                or b"RenderTooltipEvent/GatherComponents" in ui_refs["raw"]
                or "RenderTooltipEvent$GatherComponents" in ui_refs["text"]
                or "RenderTooltipEvent/GatherComponents" in ui_refs["text"]
            )
            render_post_ok = (
                b"ScreenEvent$Render$Post" in ui_refs["raw"]
                or b"ScreenEvent/Render$Post" in ui_refs["raw"]
                or "ScreenEvent$Render$Post" in ui_refs["text"]
                or "ScreenEvent/Render$Post" in ui_refs["text"]
            )
            if gather_ok:
                report.ok("PinUi 引用 Forge RenderTooltipEvent$GatherComponents")
            else:
                report.fail("dev5 PinUi 未引用 Forge RenderTooltipEvent$GatherComponents（原生提示合并）")
            if render_post_ok:
                report.ok("PinUi 引用 ScreenEvent$Render$Post")
            else:
                report.fail("dev5 PinUi 未引用 ScreenEvent$Render$Post（屏幕最后绘制确认框）")
        except (OSError, JavapError) as exc:
            report.fail(f"无法检查 PinUi 的 dev5 引用: {exc}")


def check_dev6_pin_features(product_zf, product_path, javap, report):
    pin_cells = "com.extrarawstyle.ae2us.client.pin.PinCells"
    cells_entry = pin_cells.replace(".", "/") + ".class"
    product_names = set(product_zf.namelist())
    if cells_entry not in product_names:
        report.fail(f"dev6 成品 jar 缺少类 {pin_cells} ({cells_entry})")
    else:
        report.ok(f"dev6 成品 jar 包含类 {pin_cells}")

    pin_ui = "com.extrarawstyle.ae2us.client.pin.PinUi"
    ui_entry = pin_ui.replace(".", "/") + ".class"
    if ui_entry not in product_names:
        report.fail(f"dev6 成品 jar 缺少类 {pin_ui} ({ui_entry})")
    else:
        try:
            ui_raw = product_zf.read(ui_entry)
            ui_verbose = javap.text(product_path, pin_ui, verbose=True)
            cells_slash = cells_entry[:-len(".class")]
            draw_ok = (
                "com.extrarawstyle.ae2us.client.pin.PinCells.draw" in ui_verbose
                or (cells_slash.encode("ascii") in ui_raw and b"draw" in ui_raw)
            )
            if draw_ok:
                report.ok("PinUi 调用 PinCells.draw")
            else:
                report.fail("dev6 PinUi 未调用 PinCells.draw（置顶格绘制未走 PinCells）")
        except (OSError, JavapError) as exc:
            report.fail(f"无法检查 PinUi 的 dev6 引用: {exc}")


def check_fix1_pin_features(product_zf, product_path, javap, report, include_encoding=False, report_label="0.0.3fix1"):
    mixin_class = "com.extrarawstyle.ae2us.mixin.PinMEStorageScreenMixin"
    entry = mixin_class.replace(".", "/") + ".class"
    product_names = set(product_zf.namelist())
    if entry not in product_names:
        report.fail(f"{report_label} 成品 jar 缺少类 {mixin_class} ({entry})")
        return
    try:
        raw = product_zf.read(entry)
        verbose = javap.text(product_path, mixin_class, verbose=True)
    except (OSError, JavapError) as exc:
        report.fail(f"无法检查 PinMEStorageScreenMixin 的 {report_label} 注入: {exc}")
        return

    modify_args = annotation_arguments(
        verbose, "org.spongepowered.asm.mixin.injection.ModifyArg"
    )
    if modify_args:
        report.ok("PinMEStorageScreenMixin 带 @ModifyArg 注解")
    else:
        report.fail(f"{report_label} PinMEStorageScreenMixin 缺少 @ModifyArg 注解")

    joined_args = "\n".join(modify_args)
    has_drawbg = bool(re.search(r"\bdrawBG\b", joined_args)) or b"drawBG" in raw
    if has_drawbg:
        report.ok("PinMEStorageScreenMixin @ModifyArg 目标方法为 drawBG")
    else:
        report.fail(f"{report_label} PinMEStorageScreenMixin @ModifyArg 未指向 drawBG")

    has_has_pinned_row = "hasPinnedRow" in joined_args or b"hasPinnedRow" in raw
    if has_has_pinned_row:
        report.ok("PinMEStorageScreenMixin drawBG 注入切片引用 Repo.hasPinnedRow()")
    else:
        report.fail(
            f"{report_label} PinMEStorageScreenMixin 未引用 Repo.hasPinnedRow()（drawBG 切片）"
        )

    has_blitter_dest = (
        "Blitter;dest" in joined_args
        or "Blitter.dest" in joined_args
        or (b"Blitter" in raw and b"dest" in raw)
    )
    if has_blitter_dest:
        report.ok("PinMEStorageScreenMixin drawBG 注入目标引用 Blitter.dest(II)")
    else:
        report.fail(f"{report_label} PinMEStorageScreenMixin 未引用 Blitter.dest(II)")

    pin_ui_rows = (
        "PinUi.rows" in verbose
        or "PinUi/rows" in verbose
        or (b"PinUi" in raw and b"rows" in raw)
    )
    if pin_ui_rows:
        report.ok("PinMEStorageScreenMixin 引用 PinUi.rows()")
    else:
        report.fail(f"{report_label} PinMEStorageScreenMixin 未引用 PinUi.rows()（背景偏移行数）")

    shift_ok = True
    if include_encoding:
        members = parse_verbose_members(verbose)
        member_by_name = {m["name"]: m for m in members}

        head_member = member_by_name.get("ae2us$preInstallPinButton")
        head_text = "\n".join(head_member["lines"]) if head_member else verbose
        if "PatternEncodingTermScreen" in head_text:
            report.ok("PinMEStorageScreenMixin m_7856_ HEAD 预注册仍仅限非编码终端（PatternEncodingTermScreen 过滤）")
        else:
            report.fail(
                f"{report_label} PinMEStorageScreenMixin 的 m_7856_ HEAD 预注册未按 PatternEncodingTermScreen 过滤"
            )

        for member_name in ("ae2us$openPins", "ae2us$shiftPinnedRowBackground"):
            target_member = member_by_name.get(member_name)
            if target_member is None:
                report.fail(f"{report_label} PinMEStorageScreenMixin 缺少方法 {member_name}")
                shift_ok = False
                continue
            target_code = method_code_text(target_member["lines"])
            if "PatternEncodingTermScreen" in target_code:
                report.fail(
                    f"{report_label} PinMEStorageScreenMixin.{member_name} 仍按编码终端排除置顶/背景偏移"
                )
                shift_ok = False
        if shift_ok:
            report.ok("PinMEStorageScreenMixin 编码终端与普通/无线子类共享置顶（openPins 与背景偏移不再排除编码终端）")
    elif "ae2us$openPins" in verbose:
        report.info("PinMEStorageScreenMixin 保留 0.0.3fix1 编码终端排除行为")


def check_fix2_encoding_features(product_zf, product_path, javap, ae2_index, report):
    """0.0.3fix2: 编码终端图钉按钮混入注册与 AEBaseScreen.m_7856_ 实际 populateScreen 调用。"""
    entry = ENCODING_MIXIN_CLASS.replace(".", "/") + ".class"
    product_names = set(product_zf.namelist())
    if entry not in product_names:
        report.fail(f"0.0.3fix2 成品 jar 缺少类 {ENCODING_MIXIN_CLASS} ({entry})")
        return
    report.ok(f"0.0.3fix2 成品 jar 包含类 {ENCODING_MIXIN_CLASS}")
    try:
        raw = product_zf.read(entry)
        verbose = javap.text(product_path, ENCODING_MIXIN_CLASS, verbose=True)
    except (OSError, JavapError) as exc:
        report.fail(f"无法检查 PinEncodingToolbarMixin: {exc}")
        return

    targets = mixin_target_classes(verbose)
    if targets and targets[0] == ENCODING_TARGET:
        report.ok(f"PinEncodingToolbarMixin @Mixin 目标为 {ENCODING_TARGET}")
    elif targets:
        report.fail(f"PinEncodingToolbarMixin @Mixin 目标为 {targets[0]}，预期 {ENCODING_TARGET}")
    else:
        report.fail("PinEncodingToolbarMixin 未解析到 @Mixin 目标类注解")

    inject_args = annotation_arguments(
        verbose, "org.spongepowered.asm.mixin.injection.Inject"
    )
    if not inject_args:
        report.fail("PinEncodingToolbarMixin 缺少 @Inject 注解")
        return
    joined_inject = "\n".join(inject_args)

    if inject_selectors_contain(joined_inject, "m_7856_"):
        report.ok("PinEncodingToolbarMixin @Inject method = m_7856_")
    else:
        report.fail("PinEncodingToolbarMixin @Inject method 未指向 m_7856_")

    has_invoke = bool(re.search(r'\bvalue\s*=\s*"INVOKE"', joined_inject))
    if has_invoke:
        report.ok('PinEncodingToolbarMixin @At value = "INVOKE"')
    else:
        report.fail("PinEncodingToolbarMixin @At value 不是 INVOKE")

    has_populate_target = (
        "WidgetContainer;populateScreen" in joined_inject
        or ENCODING_POPULATE_SIGNATURE in joined_inject
        or "WidgetContainer.populateScreen" in joined_inject
        or (b"WidgetContainer" in raw and b"populateScreen" in raw)
    )
    if has_populate_target:
        report.ok("PinEncodingToolbarMixin @At target 指向 WidgetContainer.populateScreen")
    else:
        report.fail("PinEncodingToolbarMixin @At target 未指向 WidgetContainer.populateScreen")

    has_shift_before = bool(
        re.search(r"At\$Shift;\.BEFORE", joined_inject)
        or re.search(r"At\.Shift\.BEFORE", joined_inject)
        or '"BEFORE"' in joined_inject
    )
    if has_shift_before:
        report.ok("PinEncodingToolbarMixin @At shift = BEFORE（populateScreen 调用前追加）")
    else:
        report.fail("PinEncodingToolbarMixin @At shift 不是 BEFORE（须在 populateScreen 调用前追加）")

    members = parse_verbose_members(verbose)
    inject_member = None
    for member in members:
        block_text = "\n".join(member["lines"])
        if "org.spongepowered.asm.mixin.injection.Inject" in block_text:
            inject_member = member
            break
    if inject_member is None:
        report.fail("PinEncodingToolbarMixin 未找到带 @Inject 的注入方法")
        return

    method_name = inject_member["name"]
    method_lines = inject_member["lines"]
    method_text = "\n".join(method_lines)
    method_code = method_code_text(method_lines)

    if "PatternEncodingTermScreen" in method_text:
        report.ok(f"PinEncodingToolbarMixin.{method_name} 以 PatternEncodingTermScreen 过滤")
    else:
        report.fail(f"PinEncodingToolbarMixin.{method_name} 未引用 PatternEncodingTermScreen（编码子类判断缺失）")

    if "PinButton.install" in method_text or "PinButton;install" in method_text:
        report.ok(f"PinEncodingToolbarMixin.{method_name} 调用 PinButton.install")
    else:
        report.fail(f"PinEncodingToolbarMixin.{method_name} 未调用 PinButton.install")

    direct_toolbar_calls = [
        line for line in method_code.splitlines()
        if "addToLeftToolbar" in line and "invoke" in line.lower()
    ]
    if direct_toolbar_calls:
        report.fail(
            f"PinEncodingToolbarMixin.{method_name} 直接调用 addToLeftToolbar（应在 populateScreen 前由 PinButton.install 入队）"
        )
    else:
        report.ok(f"PinEncodingToolbarMixin.{method_name} 未绕过 populateScreen 直接调用 addToLeftToolbar")

    direct_populate = [
        line for line in method_code.splitlines()
        if "populateScreen" in line and "invoke" in line.lower()
    ]
    if direct_populate:
        report.fail(
            f"PinEncodingToolbarMixin.{method_name} 直接调用 populateScreen（仅应为 @At 注入点）"
        )
    else:
        report.ok(f"PinEncodingToolbarMixin.{method_name} 未直接调用 populateScreen")

    found_init, declared_in, boundary = ae2_index.member_status(
        ENCODING_TARGET, "m_7856_", "method"
    )
    if found_init:
        report.ok(f"AEBaseScreen.m_7856_ 存在（声明于 {declared_in}）")
    else:
        message = f"AE2 生产 jar 的 {ENCODING_TARGET} 继承链不存在 m_7856_"
        if boundary:
            message += f"（继承链止于非 AE2 类 {boundary}）"
        report.fail(message)
        return

    try:
        base_verbose = javap.text(ae2_index.jar_path, ENCODING_TARGET, verbose=True)
    except JavapError as exc:
        report.fail(f"无法反汇编 AEBaseScreen: {exc}")
        return
    base_members = parse_verbose_members(base_verbose)
    init_member = None
    for member in base_members:
        if member["kind"] == "method" and member["name"] == "m_7856_":
            init_member = member
            break
    if init_member is None:
        report.fail("AEBaseScreen 反汇编结果中未找到 m_7856_ 方法体")
        return
    init_code = method_code_text(init_member["lines"])
    populate_hits = [
        line.strip()
        for line in init_code.splitlines()
        if "populateScreen" in line and "WidgetContainer" in line
    ]
    if populate_hits:
        report.ok(
            "AEBaseScreen.m_7856_ 实际调用 WidgetContainer.populateScreen（"
            + populate_hits[0].split("//", 1)[-1].strip()
            + "）"
        )
    else:
        report.fail("AEBaseScreen.m_7856_ 字节码中未找到 WidgetContainer.populateScreen 调用（PinEncodingToolbarMixin 注入点无效）")


def check_fix3_modal_features(product_zf, product_path, javap, ae2_index, report):
    """0.0.3fix3: PinModalMixin 抑制弹窗下终端提示 + PinUi.draw 手持物品跳过自绘提示。"""
    entry = MODAL_MIXIN_CLASS.replace(".", "/") + ".class"
    product_names = set(product_zf.namelist())
    if entry not in product_names:
        report.fail(f"0.0.3fix3 成品 jar 缺少类 {MODAL_MIXIN_CLASS} ({entry})")
        return
    report.ok(f"0.0.3fix3 成品 jar 包含类 {MODAL_MIXIN_CLASS}")
    try:
        raw = product_zf.read(entry)
        verbose = javap.text(product_path, MODAL_MIXIN_CLASS, verbose=True)
    except (OSError, JavapError) as exc:
        report.fail(f"无法检查 PinModalMixin: {exc}")
        return
    targets = mixin_target_classes(verbose)
    if targets and targets[0] == MODAL_TARGET:
        report.ok(f"PinModalMixin @Mixin 目标为 {MODAL_TARGET}")
    elif targets:
        report.fail(f"PinModalMixin @Mixin 目标为 {targets[0]}，预期 {MODAL_TARGET}")
    else:
        report.fail("PinModalMixin 未解析到 @Mixin 目标类注解")

    members = parse_verbose_members(verbose)
    modify_members = []
    for member in members:
        block_text = "\n".join(member["lines"])
        for args in annotation_arguments(
                block_text, "org.spongepowered.asm.mixin.injection.ModifyVariable"):
            if inject_selectors_contain(args, "m_88315_"):
                modify_members.append((member, args, block_text))
    if len(modify_members) >= 2:
        report.ok(f"PinModalMixin 有两处 @ModifyVariable 注入 m_88315_（实际 {len(modify_members)} 处）")
    else:
        report.fail(
            f"0.0.3fix3 PinModalMixin 应有两处 @ModifyVariable 注入 m_88315_（实际 {len(modify_members)} 处）"
        )
    ordinals = set()
    args_only_ok = True
    hide_ok = True
    for member, args, block_text in modify_members:
        ordinal_match = re.search(r"\bordinal\s*=\s*(\d+)", args)
        if ordinal_match:
            ordinals.add(int(ordinal_match.group(1)))
        else:
            args_only_ok = False
        if not re.search(r"\bargsOnly\s*=\s*true\b", args):
            args_only_ok = False
        if "PinUi.isActiveDialog" not in block_text and "PinUi;isActiveDialog" not in block_text:
            hide_ok = False
    if ordinals == {0, 1}:
        report.ok("PinModalMixin 两处 @ModifyVariable 的 ordinal 分别为 0 与 1（mouseX / mouseY）")
    else:
        report.fail(
            f"0.0.3fix3 PinModalMixin @ModifyVariable 的 ordinal 应为 0 与 1（实际 {sorted(ordinals) or '未解析'}）"
        )
    if args_only_ok:
        report.ok("PinModalMixin 两处 @ModifyVariable 均设 argsOnly = true")
    else:
        report.fail("0.0.3fix3 PinModalMixin @ModifyVariable 未全部设 argsOnly = true")
    if hide_ok:
        try:
            modal_code = ""
            for member, _args, _text in modify_members:
                modal_code += method_code_text(member["lines"])
            if "renderComponentTooltip" in modal_code:
                report.fail("PinModalMixin @ModifyVariable 注入方法仍在调用 renderComponentTooltip")
            elif re.search(r"bipush\s+-10000|sipush\s+-10000|int -10000", verbose):
                report.ok("PinModalMixin 两处 @ModifyVariable 注入方法引用 PinUi.isActiveDialog 并返回屏幕外坐标 -10000")
            else:
                report.fail("0.0.3fix3 PinModalMixin @ModifyVariable 注入方法未返回 -10000 的屏幕外坐标")
        except Exception as exc:
            report.fail(f"无法检查 PinModalMixin 的 @ModifyVariable 注入方法: {exc}")
    else:
        report.fail("0.0.3fix3 PinModalMixin @ModifyVariable 注入方法未引用 PinUi.isActiveDialog")
    tooltip_inject = None
    for member in members:
        block_text = "\n".join(member["lines"])
        for args in annotation_arguments(
                block_text, "org.spongepowered.asm.mixin.injection.Inject"):
            if inject_selectors_contain(args, "renderTooltips"):
                tooltip_inject = (member, args, block_text)
                break
        if tooltip_inject is not None:
            break
    if tooltip_inject is None:
        report.fail("0.0.3fix3 PinModalMixin 缺少指向 renderTooltips 的 @Inject")
    else:
        member, args, block_text = tooltip_inject
        at_values = inject_at_values(args)
        if "HEAD" in at_values:
            report.ok("PinModalMixin @Inject renderTooltips 的 @At 为 HEAD")
        else:
            report.fail("0.0.3fix3 PinModalMixin @Inject renderTooltips 的 @At 不是 HEAD")
        if re.search(r"\bcancellable\s*=\s*true\b", args):
            report.ok("PinModalMixin @Inject renderTooltips 设 cancellable = true")
        else:
            report.fail("0.0.3fix3 PinModalMixin @Inject renderTooltips 未设 cancellable = true")
        if "PinUi.isActiveDialog" in block_text or "PinUi;isActiveDialog" in block_text:
            report.ok(f"PinModalMixin.{member['name']} 引用 PinUi.isActiveDialog")
        else:
            report.fail(f"PinModalMixin.{member['name']} 未引用 PinUi.isActiveDialog")
        inject_code = method_code_text(member["lines"])
        if "CallbackInfo.cancel" in inject_code or "CallbackInfo;cancel" in inject_code:
            report.ok(f"PinModalMixin.{member['name']} 弹窗激活时调用 CallbackInfo.cancel()")
        else:
            report.fail(
                f"0.0.3fix3 PinModalMixin.{member['name']} 未调用 CallbackInfo.cancel()（弹窗打开时无法取消原生提示）"
            )

    found_render, declared_in, boundary = ae2_index.member_status(
        MODAL_TARGET, "m_88315_", "method"
    )
    if found_render and declared_in == MODAL_TARGET:
        report.ok(f"AEBaseScreen 显式声明 m_88315_(GuiGraphics,int,int,float)（声明于 {declared_in}）")
    elif found_render:
        report.fail(
            f"0.0.3fix3 m_88315_ 声明于 {declared_in}，预期由 {MODAL_TARGET} 显式声明"
        )
    else:
        message = f"0.0.3fix3 AE2 生产 jar 的 {MODAL_TARGET} 未显式声明 m_88315_"
        if boundary:
            message += f"（继承链止于非 AE2 类 {boundary}）"
        report.fail(message)

    found_tooltip, tooltip_in, tooltip_boundary = ae2_index.member_status(
        MODAL_TARGET, "renderTooltips", "method"
    )
    if found_tooltip and tooltip_in == MODAL_TARGET:
        report.ok(f"AEBaseScreen 显式声明 renderTooltips(GuiGraphics,int,int)（声明于 {tooltip_in}）")
    elif found_tooltip:
        report.fail(
            f"0.0.3fix3 renderTooltips 声明于 {tooltip_in}，预期由 {MODAL_TARGET} 显式声明"
        )
    else:
        message = f"0.0.3fix3 AE2 生产 jar 无 renderTooltips(GuiGraphics,int,int)（{MODAL_TARGET} 未找到）"
        if tooltip_boundary:
            message += f"（继承链止于非 AE2 类 {tooltip_boundary}）"
        report.fail(message)

    try:
        base_plain = javap.text(ae2_index.jar_path, MODAL_TARGET, verbose=False)
        base_verbose = javap.text(ae2_index.jar_path, MODAL_TARGET, verbose=True)
    except JavapError as exc:
        report.fail(f"无法反汇编 AEBaseScreen: {exc}")
        return
    declared = declared_method_signatures(base_plain)
    if MODAL_RENDER_SIGNATURE in declared:
        report.ok("AE2 生产 jar 确认存在 m_88315_(GuiGraphics,int,int,float) 签名")
    else:
        report.fail("0.0.3fix3 AE2 生产 jar 缺少 m_88315_(GuiGraphics,int,int,float) 签名")
    if MODAL_RENDER_TOOLTIPS_SIGNATURE in declared:
        report.ok("AE2 生产 jar 确认存在 renderTooltips(GuiGraphics,int,int) 签名")
    else:
        report.fail("0.0.3fix3 AE2 生产 jar 缺少 renderTooltips(GuiGraphics,int,int) 签名")
    base_members = parse_verbose_members(base_verbose)
    render_member = None
    for member in base_members:
        if member["kind"] == "method" and member["name"] == "m_88315_":
            render_member = member
            break
    if render_member is None:
        report.fail("0.0.3fix3 AEBaseScreen 反汇编结果中未找到 m_88315_ 方法体")
    else:
        render_code = method_code_text(render_member["lines"])
        if re.search(r"invokevirtual\s+#\d+\s+// Method (?:appeng/client/gui/AEBaseScreen\.)?renderTooltips:\(Lnet/minecraft/client/gui/GuiGraphics;II\)V", render_code):
            report.ok("AEBaseScreen.m_88315_ 字节码实际调用 renderTooltips，PinModalMixin 注入点有效")
        else:
            report.fail("0.0.3fix3 AEBaseScreen.m_88315_ 字节码未找到 renderTooltips 调用")

    pin_ui = "com.extrarawstyle.ae2us.client.pin.PinUi"
    ui_entry = pin_ui.replace(".", "/") + ".class"
    if ui_entry not in product_names:
        report.fail(f"0.0.3fix3 成品 jar 缺少类 {pin_ui} ({ui_entry})")
        return
    try:
        ui_verbose = javap.text(product_path, pin_ui, verbose=True)
    except (OSError, JavapError) as exc:
        report.fail(f"无法检查 PinUi.draw 的手持物品跳过逻辑: {exc}")
        return
    ui_members = parse_verbose_members(ui_verbose)
    draw_member = None
    for member in ui_members:
        if member["kind"] == "method" and member["name"] == "draw":
            draw_member = member
            break
    if draw_member is None:
        report.fail("0.0.3fix3 无法在 PinUi 反汇编结果中定位 draw 方法体")
        return
    draw_code = method_code_text(draw_member["lines"])
    draw_order = draw_code.splitlines()
    missing_markers = [marker for marker in CARRIED_ITEM_MARKERS if marker not in draw_code]
    if not missing_markers:
        report.ok(
            "PinUi.draw 按生产混淆名引用手持物品判断"
            "（LocalPlayer.f_36096_、AbstractContainerMenu.m_142621_、ItemStack.m_41619_）"
        )
    else:
        report.fail(
            "0.0.3fix3 PinUi.draw 未按生产混淆名引用手持物品判断，缺少: "
            + ", ".join(missing_markers)
        )
    tooltip_call = "GuiGraphics.m_280666_:(Lnet/minecraft/client/gui/Font;Ljava/util/List;II)V"
    tooltip_line = -1
    carried_line = -1
    for index, line in enumerate(draw_order):
        if tooltip_line < 0 and tooltip_call in line:
            tooltip_line = index
        if carried_line < 0 and "ItemStack.m_41619_" in line:
            carried_line = index
    if carried_line < 0 or tooltip_line < 0:
        report.fail("0.0.3fix3 PinUi.draw 反汇编未找到手持物品判断或自绘提示调用，无法确认跳过顺序")
    elif carried_line < tooltip_line:
        report.ok("PinUi.draw 手持物品判断位于自绘 renderComponentTooltip 调用之前（跳过自绘提示）")
    else:
        report.fail(
            "0.0.3fix3 PinUi.draw 手持物品判断不在自绘 renderComponentTooltip 调用之前"
            "（手持物品时自绘提示未跳过）"
        )


def main(argv=None):
    parser = argparse.ArgumentParser(
        description="检查 AE2US 物品置顶（Pin）成品 jar 的类、mixin 注入点、SRG 方法名与 EMI 打包情况",
    )
    parser.add_argument("ae2us_jar", help="AE2US 成品 jar 路径")
    parser.add_argument("ae2_jar", help="AE2 15.4.12 生产 jar 路径")
    parser.add_argument("--javap", default=None, help="显式指定 javap 可执行文件路径")
    args = parser.parse_args(argv)

    report = Report()
    product_path = Path(args.ae2us_jar)
    ae2_path = Path(args.ae2_jar)

    print(f"成品 jar: {product_path}")
    print(f"AE2 jar : {ae2_path}")

    if not product_path.is_file():
        report.fail(f"成品 jar 不存在: {product_path}")
    if not ae2_path.is_file():
        report.fail(f"AE2 jar 不存在: {ae2_path}")
    if report.failures:
        print("\n结果: 失败")
        return 1

    javap_bin = resolve_javap(args.javap)
    if not javap_bin:
        report.fail("找不到 javap；请设置 JAVA_HOME（Java 17）或通过 --javap 指定")
        print("\n结果: 失败")
        return 1
    report.info(f"使用 javap: {javap_bin}")
    javap = JavapTool(javap_bin)

    product_zf = open_zip(product_path, "成品 jar", report)
    ae2_zf = open_zip(ae2_path, "AE2 jar", report)
    if product_zf is None or ae2_zf is None:
        print("\n结果: 失败")
        return 1

    try:
        ae2_toml = read_zip_text(ae2_zf, "META-INF/mods.toml")
        if ae2_toml is None:
            report.fail("AE2 jar 缺少 META-INF/mods.toml，无法确认版本")
        else:
            ae2_version = find_mod_version(ae2_toml)
            if ae2_version == AE2_VERSION:
                report.ok(f"AE2 jar 版本为 {AE2_VERSION}")
            else:
                report.fail(f"AE2 jar 版本为 {ae2_version!r}，需要 {AE2_VERSION}")

        product_names = set(product_zf.namelist())

        print("\n-- Pin 类与公共契约 --")
        check_pin_contracts(product_zf, product_path, javap, report)

        product_version = read_manifest_version(product_zf)
        product_dev = dev_version_number(product_version)
        fix_number = fix1_version_number(product_version)
        require_encoding = fix_number is not None and fix_number >= 2
        require_modal = fix_number is not None and fix_number >= 3
        report.info(f"成品版本: {product_version!r}（dev 号: {product_dev}）")

        print("\n-- Mixin 注册 --")
        config = check_mixin_registration(
            product_zf, product_names, report,
            require_encoding=require_encoding, require_modal=require_modal,
        )

        refmap = {}
        if config is not None:
            refmap, loaded_refmaps = load_refmaps(product_zf, config)
            if loaded_refmaps:
                report.info("成品 jar 自带 refmap: " + ", ".join(loaded_refmaps))
            else:
                report.info("成品 jar 无 refmap；mixin 方法名按成品 jar 内的实际名称对照 AE2 生产 jar")

        print("\n-- Mixin 注入点对照 AE2 生产 jar --")
        ae2_index = Ae2JarIndex(ae2_path, javap)
        check_mixin_injections(product_path, product_names, config, ae2_index, refmap, javap, report)

        print("\n-- EMI 打包检查 --")
        check_emi_not_bundled(product_zf, product_names, report)

        if product_dev is not None and product_dev >= 5:
            print("\n-- dev5 置顶修复检查 --")
            check_dev5_pin_features(product_zf, product_path, javap, report)
        else:
            report.info("成品版本早于 dev5 或无法识别 dev 号，跳过 dev5 新增检查")
        if product_dev is not None and product_dev >= 6:
            print("\n-- dev6 置顶格绘制检查 --")
            check_dev6_pin_features(product_zf, product_path, javap, report)
        else:
            report.info("成品版本早于 dev6 或无法识别 dev 号，跳过 dev6 新增检查")
        if fix_number is not None and fix_number >= 1:
            label = f"0.0.3fix{fix_number}"
            print(f"\n-- {label} 图钉行背景偏移检查 --")
            check_fix1_pin_features(
                product_zf, product_path, javap, report,
                include_encoding=require_encoding, report_label=label,
            )
        else:
            report.info("成品版本不是 0.0.3fix1 及修复版，跳过背景偏移新增检查")
        if require_encoding:
            print("\n-- 0.0.3fix2 编码终端置顶按钮检查 --")
            check_fix2_encoding_features(product_zf, product_path, javap, ae2_index, report)
        else:
            report.info("成品版本早于 0.0.3fix2，跳过编码终端置顶按钮检查")
        if require_modal:
            print("\n-- 0.0.3fix3 清空确认弹窗模态提示检查 --")
            check_fix3_modal_features(product_zf, product_path, javap, ae2_index, report)
        else:
            report.info("成品版本早于 0.0.3fix3，跳过清空确认弹窗模态提示检查")
    finally:
        product_zf.close()
        ae2_zf.close()

    print()
    if report.failures:
        print(f"结果: 失败（{report.failures} 项失败，{report.warnings} 项警告）")
        return 1
    print(f"结果: 通过（{report.warnings} 项警告）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
