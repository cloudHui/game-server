package com.gamer.data.file.vault;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Console;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 桌面工作目录（Desktop/work）强加密压缩与解码保险箱工具。
 * <p>
 * 约定二进制封装协议（WVLT v1）：
 * <pre>
 * [4B Magic "WVLT"] [1B Version=1] [16B Random Salt] [12B Random GCM Nonce] [AES-256-GCM(ZIP) + 16B Tag]
 * </pre>
 * 密钥派生固定使用 {@code PBKDF2WithHmacSHA256}（310,000 次迭代，256 位密钥），
 * 口令仅通过环境变量 {@code WORK_VAULT_PASS} 或终端隐藏输入获取，绝不写入代码或 Git 仓库。
 *
 * @author cloud
 */
public final class WorkVault {

    /** 密文头部魔数，用于快速校验文件类型 */
    private static final byte[] MAGIC = {'W', 'V', 'L', 'T'};
    /** 协议版本号 */
    private static final byte VERSION = 1;
    /** 随机盐长度（字节） */
    private static final int SALT_BYTES = 16;
    /** AES-GCM 随机初始向量长度（字节） */
    private static final int NONCE_BYTES = 12;
    /** AES-GCM 认证标签位长（128 bit 防篡改校验） */
    private static final int GCM_TAG_BITS = 128;
    /** PBKDF2 迭代次数（OWASP 推荐防离线暴力破解下限） */
    private static final int PBKDF2_ITERATIONS = 310000;
    /** AES 密钥位长（256 bit） */
    private static final int KEY_BITS = 256;
    /** 加密口令环境变量名 */
    public static final String ENV_PASS = "WORK_VAULT_PASS";

    /** 打包时自动跳过的二进制大文件与临时产物后缀 */
    private static final List<String> SKIP_EXTENSIONS = Arrays.asList(".jar", ".log", ".tmp", ".zip", ".class");
    /** 打包时自动跳过的目录名 */
    private static final List<String> SKIP_DIRS = Arrays.asList(".git", "logs", "target", "build", "bin");

    private WorkVault() {
    }

    /**
     * 命令行入口：支持 {@code pack}、{@code unpack}、{@code verify} 三个子命令。
     *
     * @param args 命令行参数
     * @throws Exception 执行异常时非零退出
     */
    public static void main(String[] args) throws Exception {
        if (args == null || args.length < 2) {
            printUsage();
            System.exit(1);
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if ("pack".equals(action) && args.length >= 3) {
            char[] pass = readPassphrase(true);
            try {
                List<String> files = pack(Paths.get(args[1]), Paths.get(args[2]), pass);
                System.out.println("加密完成: " + args[2] + " (共打包 " + files.size() + " 个文件)");
            } finally {
                wipe(pass);
            }
        } else if ("unpack".equals(action) && args.length >= 3) {
            char[] pass = readPassphrase(false);
            try {
                List<String> files = unpack(Paths.get(args[1]), Paths.get(args[2]), pass);
                System.out.println("解密还原完成: " + args[2] + " (共还原 " + files.size() + " 个文件)");
            } finally {
                wipe(pass);
            }
        } else if ("verify".equals(action)) {
            char[] pass = readPassphrase(false);
            try {
                List<String> files = verify(Paths.get(args[1]), pass);
                System.out.println("校验通过，包含 " + files.size() + " 个加密文件:");
                for (String entry : files) {
                    System.out.println("  - " + entry);
                }
            } finally {
                wipe(pass);
            }
        } else {
            printUsage();
            System.exit(1);
        }
    }

    /**
     * 将源目录中的文本脚本与配置压缩后进行 AES-256-GCM 认证加密并输出密文文件。
     *
     * @param sourceDir 待加密目录（如 Desktop/work）
     * @param vaultFile 输出密文文件路径
     * @param pass      用户口令字符数组
     * @return 实际打入密文包的相对路径列表
     * @throws IOException              读写目录失败时抛出
     * @throws GeneralSecurityException 加密失败时抛出
     */
    public static List<String> pack(Path sourceDir, Path vaultFile, char[] pass)
            throws IOException, GeneralSecurityException {
        Path root = sourceDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            throw new IOException("源目录不存在: " + root);
        }
        List<String> entries = new ArrayList<String>();
        byte[] zipBytes = zipDirectory(root, entries);
        byte[] encrypted = encryptBytes(zipBytes, pass);
        Path target = vaultFile.toAbsolutePath().normalize();
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.write(target, encrypted);
        return entries;
    }

    /**
     * 校验密文签名与口令正确性，但不写磁盘，仅返回内部包含的文件清单。
     *
     * @param vaultFile 密文文件路径
     * @param pass      用户口令字符数组
     * @return 内部文件相对路径列表
     * @throws IOException              文件读取失败时抛出
     * @throws GeneralSecurityException 口令错误或密文损坏时抛出
     */
    public static List<String> verify(Path vaultFile, char[] pass) throws IOException, GeneralSecurityException {
        byte[] zipBytes = decryptBytes(Files.readAllBytes(vaultFile), pass);
        List<String> entries = new ArrayList<String>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.add(entry.getName());
                }
            }
        }
        return entries;
    }

    /**
     * 解密密文包并安全解压还原到目标目录（内置 Zip-Slip 路径穿越拦截）。
     *
     * @param vaultFile 密文文件路径
     * @param targetDir 目标还原目录
     * @param pass      用户口令字符数组
     * @return 实际还原的文件相对路径列表
     * @throws IOException              读写或路径非法时抛出
     * @throws GeneralSecurityException 口令错误或密文被篡改时抛出
     */
    public static List<String> unpack(Path vaultFile, Path targetDir, char[] pass)
            throws IOException, GeneralSecurityException {
        byte[] zipBytes = decryptBytes(Files.readAllBytes(vaultFile), pass);
        Path root = targetDir.toAbsolutePath().normalize();
        Files.createDirectories(root);
        List<String> restored = new ArrayList<String>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                Path outPath = root.resolve(entry.getName()).normalize();
                if (!outPath.startsWith(root)) {
                    throw new IOException("拦截非法解压路径: " + entry.getName());
                }
                if (outPath.getParent() != null) {
                    Files.createDirectories(outPath.getParent());
                }
                Files.write(outPath, readStream(zin));
                restored.add(entry.getName());
            }
        }
        return restored;
    }

    /**
     * 将目录下非大体积二进制的文件按排序顺序压入内存 ZIP 字节数组。
     */
    private static byte[] zipDirectory(final Path root, final List<String> entries) throws IOException {
        final List<Path> files = new ArrayList<Path>();
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root) && SKIP_DIRS.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
                for (String ext : SKIP_EXTENSIONS) {
                    if (lower.endsWith(ext)) {
                        return FileVisitResult.CONTINUE;
                    }
                }
                files.add(file);
                return FileVisitResult.CONTINUE;
            }
        });
        Collections.sort(files);

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (ZipOutputStream zout = new ZipOutputStream(buf, StandardCharsets.UTF_8)) {
            for (Path file : files) {
                String rel = root.relativize(file).toString().replace('\\', '/');
                zout.putNextEntry(new ZipEntry(rel));
                zout.write(Files.readAllBytes(file));
                zout.closeEntry();
                entries.add(rel);
            }
        }
        return buf.toByteArray();
    }

    /**
     * 使用随机盐 + 随机 Nonce 执行 AES-256-GCM 认证加密并拼装 WVLT 协议头。
     */
    private static byte[] encryptBytes(byte[] plain, char[] pass) throws IOException, GeneralSecurityException {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT_BYTES];
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(salt);
        random.nextBytes(nonce);

        SecretKey key = deriveKey(pass, salt);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, nonce));
        byte[] cipherText = cipher.doFinal(plain);

        ByteArrayOutputStream out = new ByteArrayOutputStream(MAGIC.length + 1 + SALT_BYTES + NONCE_BYTES + cipherText.length);
        DataOutputStream dos = new DataOutputStream(out);
        dos.write(MAGIC);
        dos.writeByte(VERSION);
        dos.write(salt);
        dos.write(nonce);
        dos.write(cipherText);
        return out.toByteArray();
    }

    /**
     * 解析 WVLT 协议头并执行 AES-256-GCM 认证解密（口令不对或密文被改动会立即抛出认证异常）。
     */
    private static byte[] decryptBytes(byte[] vaultData, char[] pass) throws IOException, GeneralSecurityException {
        if (vaultData.length < MAGIC.length + 1 + SALT_BYTES + NONCE_BYTES + 16) {
            throw new IOException("密文文件格式无效或长度不足");
        }
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(vaultData));
        byte[] magic = new byte[MAGIC.length];
        dis.readFully(magic);
        if (!Arrays.equals(MAGIC, magic)) {
            throw new IOException("不是有效的 WVLT 加密备份文件");
        }
        byte version = dis.readByte();
        if (version != VERSION) {
            throw new IOException("不支持的密文协议版本: " + version);
        }
        byte[] salt = new byte[SALT_BYTES];
        byte[] nonce = new byte[NONCE_BYTES];
        dis.readFully(salt);
        dis.readFully(nonce);
        byte[] cipherText = readStream(dis);

        SecretKey key = deriveKey(pass, salt);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, nonce));
        return cipher.doFinal(cipherText);
    }

    /**
     * 通过 PBKDF2WithHmacSHA256 从用户口令派生 256 位 AES 密钥。
     */
    private static SecretKey deriveKey(char[] pass, byte[] salt) throws GeneralSecurityException {
        if (pass == null || pass.length == 0) {
            throw new GeneralSecurityException("加密口令不能为空");
        }
        PBEKeySpec spec = new PBEKeySpec(pass, salt, PBKDF2_ITERATIONS, KEY_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return new SecretKeySpec(factory.generateSecret(spec).getEncoded(), "AES");
        } finally {
            spec.clearPassword();
        }
    }

    /**
     * 从环境变量或控制台隐藏输入读取口令（打包时二次确认防止输错导致无法找回）。
     */
    private static char[] readPassphrase(boolean confirmTwice) throws IOException {
        String envPass = System.getenv(ENV_PASS);
        if (envPass != null && !envPass.isEmpty()) {
            return envPass.toCharArray();
        }
        Console console = System.console();
        if (console == null) {
            throw new IOException("非交互终端下请先设置环境变量 " + ENV_PASS);
        }
        char[] first = console.readPassword("请输入加密口令: ");
        if (first == null || first.length < 8) {
            wipe(first);
            throw new IOException("口令长度至少 8 位（建议包含字母+数字+符号）");
        }
        if (confirmTwice) {
            char[] second = console.readPassword("请再次确认口令: ");
            boolean matched = second != null && Arrays.equals(first, second);
            wipe(second);
            if (!matched) {
                wipe(first);
                throw new IOException("两次输入的口令不一致，已中止打包");
            }
        }
        return first;
    }

    /**
     * 读取输入流全部剩余字节。
     */
    private static byte[] readStream(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int len;
        while ((len = in.read(chunk)) != -1) {
            buf.write(chunk, 0, len);
        }
        return buf.toByteArray();
    }

    /**
     * 使用完毕后立即覆写内存中的口令字符数组。
     */
    private static void wipe(char[] chars) {
        if (chars != null) {
            Arrays.fill(chars, '\0');
        }
    }

    /**
     * 打印命令行使用帮助。
     */
    private static void printUsage() {
        System.out.println("用法: java com.gamer.data.file.vault.WorkVault <pack|unpack|verify> ...");
        System.out.println("  pack   <源目录>   <密文路径>   压缩并 AES-256-GCM 加密目录（自动跳过 .jar/.log/.tmp）");
        System.out.println("  unpack <密文路径> <目标目录>   解密并还原目录");
        System.out.println("  verify <密文路径>             校验口令并列出密文内包含的文件");
    }
}
