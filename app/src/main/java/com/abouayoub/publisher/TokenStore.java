package com.abouayoub.publisher;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public class TokenStore {
    private static final String PREFS_NAME = "github_publisher_prefs";
    private static final String KEY_OWNER = "owner";
    private static final String KEY_REPO = "repo";
    private static final String KEY_TOKEN_ENC = "token_enc";
    private static final String KEY_ALIAS = "abouayoub_publisher_token_key";
    private static final String DEFAULT_OWNER = "belaroug";
    private static final String DEFAULT_REPO = "abouayoub-store";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SharedPreferences prefs;

    public TokenStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public String getOwner() {
        String v = prefs.getString(KEY_OWNER, DEFAULT_OWNER);
        return v == null || v.trim().isEmpty() ? DEFAULT_OWNER : v.trim();
    }

    public String getRepo() {
        String v = prefs.getString(KEY_REPO, DEFAULT_REPO);
        return v == null || v.trim().isEmpty() ? DEFAULT_REPO : v.trim();
    }

    public String getToken() {
        String enc = prefs.getString(KEY_TOKEN_ENC, "");
        if (enc == null || enc.isEmpty()) {
            return "";
        }
        try {
            byte[] combined = Base64.decode(enc, Base64.NO_WRAP);
            if (combined.length <= IV_LENGTH) {
                return "";
            }
            byte[] iv = new byte[IV_LENGTH];
            byte[] ciphertext = new byte[combined.length - IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            System.arraycopy(combined, IV_LENGTH, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public boolean hasToken() {
        return !getToken().isEmpty();
    }

    public void save(String owner, String repo, String token) throws Exception {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_OWNER, owner.trim());
        editor.putString(KEY_REPO, repo.trim());
        String cleanToken = token == null ? "" : token.trim();
        if (cleanToken.isEmpty()) {
            editor.remove(KEY_TOKEN_ENC);
        } else {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(cleanToken.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            editor.putString(KEY_TOKEN_ENC, Base64.encodeToString(combined, Base64.NO_WRAP));
        }
        editor.apply();
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            KeyStore.SecretKeyEntry entry = (KeyStore.SecretKeyEntry) keyStore.getEntry(KEY_ALIAS, null);
            return entry.getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        generator.init(spec);
        return generator.generateKey();
    }
}
