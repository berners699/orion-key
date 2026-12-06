package com.orionkey.license;

import com.orionkey.constant.ErrorCode;
import com.orionkey.entity.CardKey;
import com.orionkey.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

@Component
public class CardLicenseSecret {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Pattern MANAGED_FORMAT = Pattern.compile(
            "[A-Z0-9]{2,12}-(?:T01|D01|W07|M30|Q90|Y365|PER|CNT)(?:-[" + ALPHABET + "]{5}){4}");
    private static final int NONCE_BYTES = 12;

    private final SecureRandom random = new SecureRandom();
    private final String prefix;
    private final SecretKeySpec encryptionKey;

    public CardLicenseSecret(@Value("${card-license.prefix:XY}") String prefix,
                             @Value("${card-license.encryption-key:}") String encryptionKey) {
        if (!prefix.matches("[A-Z0-9]{2,12}")) {
            throw new IllegalArgumentException("CARD_LICENSE_PREFIX 必须为 2 至 12 位大写字母或数字");
        }
        if (!encryptionKey.isEmpty() && encryptionKey.length() < 32) {
            throw new IllegalArgumentException("CARD_LICENSE_ENCRYPTION_KEY 至少需要 32 个字符");
        }
        this.prefix = prefix;
        this.encryptionKey = encryptionKey.isEmpty() ? null : new SecretKeySpec(sha256(encryptionKey), "AES");
    }

    public boolean hasManagedFormat(String code) {
        return MANAGED_FORMAT.matcher(code).matches();
    }

    public String generate(CardLicenseType type) {
        StringBuilder code = new StringBuilder(prefix).append('-').append(type.name());
        for (int group = 0; group < 4; group++) {
            code.append('-');
            for (int character = 0; character < 5; character++) {
                code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
        }
        return code.toString();
    }

    public String digest(String code) {
        return HexFormat.of().formatHex(sha256(code));
    }

    public String encrypt(String code, String digest) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        byte[] encrypted = crypt(Cipher.ENCRYPT_MODE, nonce, digest, code.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + encrypted.length)
                .put(nonce).put(encrypted).array());
    }

    public String reveal(CardKey card) {
        if (card.getLicenseDigest() == null) {
            return card.getContent();
        }
        ByteBuffer encoded = ByteBuffer.wrap(Base64.getDecoder().decode(card.getContent()));
        byte[] nonce = new byte[NONCE_BYTES];
        encoded.get(nonce);
        byte[] encrypted = new byte[encoded.remaining()];
        encoded.get(encrypted);
        return new String(crypt(Cipher.DECRYPT_MODE, nonce, card.getLicenseDigest(), encrypted), StandardCharsets.UTF_8);
    }

    private byte[] crypt(int mode, byte[] nonce, String digest, byte[] value) {
        if (encryptionKey == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "请先配置卡密加密密钥 CARD_LICENSE_ENCRYPTION_KEY");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, encryptionKey, new GCMParameterSpec(128, nonce));
            cipher.updateAAD(digest.getBytes(StandardCharsets.US_ASCII));
            return cipher.doFinal(value);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("无法处理卡密密文", e);
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
