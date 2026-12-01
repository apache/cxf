/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package org.apache.cxf.rs.security.oauth2.utils.crypto;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.security.auth.DestroyFailedException;

import org.apache.cxf.rs.security.oauth2.common.Client;
import org.apache.cxf.rs.security.oauth2.common.OAuthPermission;
import org.apache.cxf.rs.security.oauth2.common.ServerAccessToken;
import org.apache.cxf.rs.security.oauth2.common.UserSubject;
import org.apache.cxf.rs.security.oauth2.grants.code.ServerAuthorizationCodeGrant;
import org.apache.cxf.rs.security.oauth2.provider.OAuthDataProvider;
import org.apache.cxf.rs.security.oauth2.tokens.refresh.RefreshToken;
import org.apache.cxf.rt.security.crypto.CryptoUtils;
import org.apache.cxf.rt.security.crypto.KeyProperties;


/**
 * Default Model Encryption helpers
 */
public final class ModelEncryptionSupport {
    public static final String SEP = "|";

    private static final String ESCAPED_CHARS = "%|.,=[]{} ";
    private static final HexFormat HEX_FORMAT = HexFormat.of().withUpperCase();
    private static final int ACCESS_TOKEN_PARTS = 13;
    private static final int REFRESH_TOKEN_PARTS = ACCESS_TOKEN_PARTS + 1;
    private static final int CLIENT_PARTS = 14;
    private static final int CODE_GRANT_PARTS = 10;

    private static final String DEFAULT_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int DEFAULT_IV_SIZE = 12;
    private static final int DEFAULT_AUTH_TAG_LENGTH = 128;

    private ModelEncryptionSupport() {
    }

    public static String encryptClient(Client client, Key secretKey) throws SecurityException {
        return encryptClient(client, secretKey, null);
    }

    public static String encryptClient(Client client, Key secretKey,
                                       KeyProperties props) throws SecurityException {
        String tokenSequence = tokenizeClient(client);
        return encryptSequence(tokenSequence, secretKey, props);
    }

    public static String encryptAccessToken(ServerAccessToken token, Key secretKey) throws SecurityException {
        return encryptAccessToken(token, secretKey, null);
    }

    public static String encryptAccessToken(ServerAccessToken token, Key secretKey,
                                            KeyProperties props) throws SecurityException {
        String tokenSequence = tokenizeServerToken(token);
        return encryptSequence(tokenSequence, secretKey, props);
    }

    public static String encryptRefreshToken(RefreshToken token, Key secretKey) throws SecurityException {
        return encryptRefreshToken(token, secretKey, null);
    }

    public static String encryptRefreshToken(RefreshToken token, Key secretKey,
                                             KeyProperties props) throws SecurityException {
        String tokenSequence = tokenizeRefreshToken(token);

        return encryptSequence(tokenSequence, secretKey, props);
    }

    public static String encryptCodeGrant(ServerAuthorizationCodeGrant grant, Key secretKey)
        throws SecurityException {
        return encryptCodeGrant(grant, secretKey, null);
    }

    public static String encryptCodeGrant(ServerAuthorizationCodeGrant grant, Key secretKey,
                                          KeyProperties props) throws SecurityException {
        String tokenSequence = tokenizeCodeGrant(grant);

        return encryptSequence(tokenSequence, secretKey, props);
    }

    public static Client decryptClient(String encodedSequence, String encodedSecretKey)
        throws SecurityException {
        return decryptClient(encodedSequence, encodedSecretKey, null);
    }

    public static Client decryptClient(String encodedSequence, String encodedSecretKey,
                                       KeyProperties props) throws SecurityException {
        SecretKey key = CryptoUtils.decodeSecretKey(encodedSecretKey,
                                                    props == null ? "AES" : props.getKeyAlgo());
        Client client = decryptClient(encodedSequence, key, props);

        // Clean the secret key from memory when we're done
        try {
            key.destroy();
        } catch (DestroyFailedException ex) {
            // ignore
        }

        return client;
    }

    public static Client decryptClient(String encodedSequence, Key secretKey) throws SecurityException {
        return decryptClient(encodedSequence, secretKey, null);
    }

    public static Client decryptClient(String encodedData, Key secretKey,
                                       KeyProperties props) throws SecurityException {
        String decryptedSequence = decryptSequence(encodedData, secretKey, props);
        return recreateClient(decryptedSequence);
    }

    public static ServerAccessToken decryptAccessToken(OAuthDataProvider provider,
                                                 String encodedToken,
                                                 String encodedSecretKey) throws SecurityException {
        return decryptAccessToken(provider, encodedToken, encodedSecretKey, null);
    }

    public static ServerAccessToken decryptAccessToken(OAuthDataProvider provider,
                                                 String encodedToken,
                                                 String encodedSecretKey,
                                                 KeyProperties props) throws SecurityException {
        SecretKey key = CryptoUtils.decodeSecretKey(encodedSecretKey,
                                                    props == null ? "AES" : props.getKeyAlgo());
        ServerAccessToken serverAccessToken = decryptAccessToken(provider, encodedToken, key, props);

        // Clean the secret key from memory when we're done
        try {
            key.destroy();
        } catch (DestroyFailedException ex) {
            // ignore
        }

        return serverAccessToken;
    }

    public static ServerAccessToken decryptAccessToken(OAuthDataProvider provider,
                                                 String encodedToken,
                                                 Key secretKey) throws SecurityException {
        return decryptAccessToken(provider, encodedToken, secretKey, null);
    }

    public static ServerAccessToken decryptAccessToken(OAuthDataProvider provider,
                                                 String encodedData,
                                                 Key secretKey,
                                                 KeyProperties props) throws SecurityException {
        String decryptedSequence = decryptSequence(encodedData, secretKey, props);
        return recreateAccessToken(provider, encodedData, decryptedSequence);
    }

    public static RefreshToken decryptRefreshToken(OAuthDataProvider provider,
                                                   String encodedToken,
                                                   String encodedSecretKey) throws SecurityException {
        return decryptRefreshToken(provider, encodedToken, encodedSecretKey, null);
    }

    public static RefreshToken decryptRefreshToken(OAuthDataProvider provider,
                                                  String encodedToken,
                                                  String encodedSecretKey,
                                                  KeyProperties props) throws SecurityException {
        SecretKey key = CryptoUtils.decodeSecretKey(encodedSecretKey,
                                                    props == null ? "AES" : props.getKeyAlgo());
        RefreshToken refreshToken = decryptRefreshToken(provider, encodedToken, key, props);

        // Clean the secret key from memory when we're done
        try {
            key.destroy();
        } catch (DestroyFailedException ex) {
            // ignore
        }

        return refreshToken;
    }

    public static RefreshToken decryptRefreshToken(OAuthDataProvider provider,
                                                   String encodedToken,
                                                   Key key) throws SecurityException {
        return decryptRefreshToken(provider, encodedToken, key, null);
    }

    public static RefreshToken decryptRefreshToken(OAuthDataProvider provider,
                                                   String encodedData,
                                                   Key key,
                                                   KeyProperties props) throws SecurityException {
        String decryptedSequence = decryptSequence(encodedData, key, props);
        return recreateRefreshToken(provider, encodedData, decryptedSequence);
    }

    public static ServerAuthorizationCodeGrant decryptCodeGrant(OAuthDataProvider provider,
                                                   String encodedToken,
                                                   String encodedSecretKey) throws SecurityException {
        return decryptCodeGrant(provider, encodedToken, encodedSecretKey, null);
    }

    public static ServerAuthorizationCodeGrant decryptCodeGrant(OAuthDataProvider provider,
                                                  String encodedToken,
                                                  String encodedSecretKey,
                                                  KeyProperties props) throws SecurityException {
        SecretKey key = CryptoUtils.decodeSecretKey(encodedSecretKey,
                                                    props == null ? "AES" : props.getKeyAlgo());
        ServerAuthorizationCodeGrant authzCodeGrant = decryptCodeGrant(provider, encodedToken, key, props);

        // Clean the secret key from memory when we're done
        try {
            key.destroy();
        } catch (DestroyFailedException ex) {
            // ignore
        }

        return authzCodeGrant;
    }

    public static ServerAuthorizationCodeGrant decryptCodeGrant(OAuthDataProvider provider,
                                                   String encodedToken,
                                                   Key key) throws SecurityException {
        return decryptCodeGrant(provider, encodedToken, key, null);
    }

    public static ServerAuthorizationCodeGrant decryptCodeGrant(OAuthDataProvider provider,
                                                   String encodedData,
                                                   Key key,
                                                   KeyProperties props) throws SecurityException {
        String decryptedSequence = decryptSequence(encodedData, key, props);
        return recreateCodeGrant(provider, decryptedSequence);
    }

    /**
     * Encrypts the sequence. When no explicit KeyProperties are supplied the
     * authenticated AES/GCM transformation is used, with a random IV prepended
     * to the ciphertext. The previous default (the JCE "AES" shorthand, i.e.
     * AES/ECB/PKCS5Padding) produced deterministic, malleable ciphertexts which
     * a client holding several tokens could cut and splice block-by-block to
     * forge token state; pass explicit KeyProperties only if a legacy
     * transformation must be retained.
     */
    private static String encryptSequence(String sequence, Key secretKey,
                                          KeyProperties props) throws SecurityException {
        if (props != null) {
            return CryptoUtils.encryptSequence(sequence, secretKey, props);
        }
        byte[] iv = CryptoUtils.generateSecureRandomBytes(DEFAULT_IV_SIZE);
        byte[] cipherText = CryptoUtils.encryptBytes(sequence.getBytes(StandardCharsets.UTF_8),
                                                     secretKey, gcmProperties(iv));
        try {
            int outLength = Math.addExact(iv.length, cipherText.length);
            byte[] out = new byte[outLength];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(cipherText, 0, out, iv.length, cipherText.length);
            return CryptoUtils.encodeBytes(out);
        } catch (ArithmeticException e) {
            throw new SecurityException("Encrypted data size overflow", e);
        }
    }

    private static String decryptSequence(String encodedData, Key secretKey,
                                          KeyProperties props) throws SecurityException {
        if (props != null) {
            return CryptoUtils.decryptSequence(encodedData, secretKey, props);
        }
        byte[] bytes = CryptoUtils.decodeSequence(encodedData);
        if (bytes.length <= DEFAULT_IV_SIZE) {
            throw new SecurityException();
        }
        KeyProperties gcmProps = gcmProperties(Arrays.copyOf(bytes, DEFAULT_IV_SIZE));
        byte[] decrypted = CryptoUtils.decryptBytes(
            Arrays.copyOfRange(bytes, DEFAULT_IV_SIZE, bytes.length), secretKey, gcmProps);
        return new String(decrypted, StandardCharsets.UTF_8);
    }

    private static KeyProperties gcmProperties(byte[] iv) {
        KeyProperties props = new KeyProperties(DEFAULT_TRANSFORMATION);
        props.setAlgoSpec(new GCMParameterSpec(DEFAULT_AUTH_TAG_LENGTH, iv));
        return props;
    }

    public static ServerAccessToken recreateAccessToken(OAuthDataProvider provider,
                                                  String newTokenKey,
                                                  String decryptedSequence) throws SecurityException {
        return recreateAccessToken(provider, newTokenKey, getParts(decryptedSequence, ACCESS_TOKEN_PARTS));
    }

    public static RefreshToken recreateRefreshToken(OAuthDataProvider provider,
                                                    String newTokenKey,
                                                    String decryptedSequence) throws SecurityException {
        String[] parts = getParts(decryptedSequence, REFRESH_TOKEN_PARTS);
        ServerAccessToken token = recreateAccessToken(provider, newTokenKey, parts);
        return new RefreshToken(token,
                                newTokenKey,
                                parseSimpleList(parts[parts.length - 1]));
    }

    public static ServerAuthorizationCodeGrant recreateCodeGrant(OAuthDataProvider provider,
        String decryptedSequence) throws SecurityException {
        return recreateCodeGrantInternal(provider, decryptedSequence);
    }

    public static Client recreateClient(String sequence) throws SecurityException {
        return recreateClientInternal(sequence);
    }

    private static ServerAccessToken recreateAccessToken(OAuthDataProvider provider,
                                                  String newTokenKey,
                                                  String[] parts) {


        @SuppressWarnings("serial")
        final ServerAccessToken newToken = new ServerAccessToken(provider.getClient(getStringPart(parts[4])),
                                                                 getStringPart(parts[1]),
                                                                 newTokenKey == null
                                                                     ? getStringPart(parts[0]) : newTokenKey,
                                                                 Long.parseLong(parts[2]),
                                                                 Long.parseLong(parts[3])) {
        };

        newToken.setRefreshToken(getStringPart(parts[5]));
        newToken.setGrantType(getStringPart(parts[6]));
        newToken.setAudiences(parseSimpleList(parts[7]));
        newToken.setParameters(parseSimpleMap(parts[8]));

        // Permissions
        if (!parts[9].trim().isEmpty()) {
            List<OAuthPermission> perms = new LinkedList<>();
            String[] allPermParts = parts[9].split("\\.", -1);
            for (int i = 0; i + 4 < allPermParts.length; i = i + 5) {
                OAuthPermission perm = new OAuthPermission(getStringPart(allPermParts[i]),
                                                           getStringPart(allPermParts[i + 1]));
                perm.setDefaultPermission(Boolean.parseBoolean(allPermParts[i + 2]));
                perm.setHttpVerbs(parseSimpleList(allPermParts[i + 3]));
                perm.setUris(parseSimpleList(allPermParts[i + 4]));
                perms.add(perm);
            }
            newToken.setScopes(perms);
        }
        //Client verifier:
        newToken.setClientCodeVerifier(getStringPart(parts[10]));
        //UserSubject:
        newToken.setSubject(recreateUserSubject(parts[11]));

        newToken.setExtraProperties(parseSimpleMap(parts[12]));

        return newToken;
    }

    private static String tokenizeRefreshToken(RefreshToken token) {
        String seq = tokenizeServerToken(token);
        return seq + SEP + tokenizeList(token.getAccessTokens());
    }

    private static String tokenizeServerToken(ServerAccessToken token) {
        StringBuilder state = new StringBuilder();
        // 0: key
        state.append(tokenizeString(token.getTokenKey()));
        // 1: type
        state.append(SEP);
        state.append(tokenizeString(token.getTokenType()));
        // 2: expiresIn
        state.append(SEP);
        state.append(token.getExpiresIn());
        // 3: issuedAt
        state.append(SEP);
        state.append(token.getIssuedAt());
        // 4: client id
        state.append(SEP);
        state.append(tokenizeString(token.getClient().getClientId()));
        // 5: refresh token
        state.append(SEP);
        state.append(tokenizeString(token.getRefreshToken()));
        // 6: grant type
        state.append(SEP);
        state.append(tokenizeString(token.getGrantType()));
        // 7: audience
        state.append(SEP);
        state.append(tokenizeList(token.getAudiences()));
        // 8: other parameters
        state.append(SEP);
        state.append(tokenizeMap(token.getParameters()));
        // 9: permissions
        state.append(SEP);
        if (token.getScopes().isEmpty()) {
            state.append(' ');
        } else {
            boolean first = true;
            for (OAuthPermission p : token.getScopes()) {
                if (!first) {
                    // same separator as between the fields of a permission:
                    // the reader splits on '.' and consumes five parts per permission
                    state.append('.');
                }
                first = false;
                // 9.1
                state.append(tokenizeString(p.getPermission()));
                state.append('.');
                // 9.2
                state.append(tokenizeString(p.getDescription()));
                state.append('.');
                // 9.3
                state.append(p.isDefaultPermission());
                state.append('.');
                // 9.4
                state.append(tokenizeList(p.getHttpVerbs()));
                state.append('.');
                // 9.5
                state.append(tokenizeList(p.getUris()));
            }
        }
        state.append(SEP);
        // 10: code verifier
        state.append(tokenizeString(token.getClientCodeVerifier()));
        state.append(SEP);
        // 11: user subject
        tokenizeUserSubject(state, token.getSubject());
        // 13: extra properties
        state.append(SEP);
        state.append(tokenizeMap(token.getExtraProperties()));
        return state.toString();
    }


    private static Client recreateClientInternal(String sequence) {
        String[] parts = getParts(sequence, CLIENT_PARTS);
        Client c = new Client(getStringPart(parts[0]),
                              getStringPart(parts[1]),
                              Boolean.parseBoolean(parts[2]),
                              getStringPart(parts[3]), getStringPart(parts[4]));
        c.setApplicationDescription(getStringPart(parts[5]));
        c.setApplicationLogoUri(getStringPart(parts[6]));
        c.setApplicationCertificates(parseSimpleList(parts[7]));
        c.setAllowedGrantTypes(parseSimpleList(parts[8]));
        c.setRedirectUris(parseSimpleList(parts[9]));
        c.setRegisteredScopes(parseSimpleList(parts[10]));
        c.setRegisteredAudiences(parseSimpleList(parts[11]));
        c.setProperties(parseSimpleMap(parts[12]));
        c.setSubject(recreateUserSubject(parts[13]));
        return c;
    }
    private static String tokenizeClient(Client client) {
        StringBuilder state = new StringBuilder();
        // 0: id
        state.append(tokenizeString(client.getClientId()));
        state.append(SEP);
        // 1: secret
        state.append(tokenizeString(client.getClientSecret()));
        state.append(SEP);
        // 2: confidentiality
        state.append(client.isConfidential());
        state.append(SEP);
        // 3: app name
        state.append(tokenizeString(client.getApplicationName()));
        state.append(SEP);
        // 4: app web URI
        state.append(tokenizeString(client.getApplicationWebUri()));
        state.append(SEP);
        // 5: app description
        state.append(tokenizeString(client.getApplicationDescription()));
        state.append(SEP);
        // 6: app logo URI
        state.append(tokenizeString(client.getApplicationLogoUri()));
        state.append(SEP);
        // 7: app certificates
        state.append(tokenizeList(client.getApplicationCertificates()));
        state.append(SEP);
        // 8: grants
        state.append(tokenizeList(client.getAllowedGrantTypes()));
        state.append(SEP);
        // 9: redirect URIs
        state.append(tokenizeList(client.getRedirectUris()));
        state.append(SEP);
        // 10: registered scopes
        state.append(tokenizeList(client.getRegisteredScopes()));
        state.append(SEP);
        // 11: registered audiences
        state.append(tokenizeList(client.getRegisteredAudiences()));
        state.append(SEP);
        // 12: properties
        state.append(tokenizeMap(client.getProperties()));
        state.append(SEP);
        // 13: subject
        tokenizeUserSubject(state, client.getSubject());

        return state.toString();
    }
    private static ServerAuthorizationCodeGrant recreateCodeGrantInternal(OAuthDataProvider provider,
                                                                          String sequence) {
        String[] parts = getParts(sequence, CODE_GRANT_PARTS);
        ServerAuthorizationCodeGrant grant =
            new ServerAuthorizationCodeGrant(provider.getClient(getStringPart(parts[0])),
                                             getStringPart(parts[1]),
                                             Long.parseLong(parts[2]),
                                             Long.parseLong(parts[3]));
        grant.setRedirectUri(getStringPart(parts[4]));
        grant.setAudience(getStringPart(parts[5]));
        grant.setClientCodeChallenge(getStringPart(parts[6]));
        grant.setApprovedScopes(parseSimpleList(parts[7]));
        grant.setSubject(recreateUserSubject(parts[8]));
        grant.setExtraProperties(parseSimpleMap(parts[9]));
        return grant;
    }
    private static String tokenizeCodeGrant(ServerAuthorizationCodeGrant grant) {
        StringBuilder state = new StringBuilder();
        // 0: client id
        state.append(tokenizeString(grant.getClient().getClientId()));
        state.append(SEP);
        // 1: code
        state.append(tokenizeString(grant.getCode()));
        state.append(SEP);
        // 2: expiresIn
        state.append(grant.getExpiresIn());
        state.append(SEP);
        // 3: issuedAt
        state.append(grant.getIssuedAt());
        state.append(SEP);
        // 4: redirect URI
        state.append(tokenizeString(grant.getRedirectUri()));
        state.append(SEP);
        // 5: audience
        state.append(tokenizeString(grant.getAudience()));
        state.append(SEP);
        // 6: code challenge
        state.append(tokenizeString(grant.getClientCodeChallenge()));
        state.append(SEP);
        // 7: approved scopes
        state.append(tokenizeList(grant.getApprovedScopes()));
        state.append(SEP);
        // 8: subject
        tokenizeUserSubject(state, grant.getSubject());
        // 9: extra properties
        state.append(SEP);
        state.append(tokenizeMap(grant.getExtraProperties()));
        return state.toString();
    }

    public static String getStringPart(String str) {
        return " ".equals(str) ? null : unescape(str);
    }

    private static String prepareSimpleString(String str) {
        return str.trim().isEmpty() ? "" : str.substring(1, str.length() - 1);
    }

    private static List<String> parseSimpleList(String listStr) {
        List<String> list = new LinkedList<>();
        for (String value : splitSimpleList(listStr)) {
            list.add(getStringPart(value));
        }
        return list;
    }

    private static String[] splitSimpleList(String listStr) {
        String pureStringList = prepareSimpleString(listStr);
        return pureStringList.isEmpty() ? new String[0] : pureStringList.split(",", -1);
    }

    public static Map<String, String> parseSimpleMap(String mapStr) {
        Map<String, String> props = new HashMap<>();
        for (String entry : splitSimpleList(mapStr)) {
            String[] pair = entry.split("=", -1);
            if (pair.length != 2) {
                throw new SecurityException("Invalid map entry");
            }
            props.put(getStringPart(pair[0]), getStringPart(pair[1]));
        }
        return props;
    }

    public static String[] getParts(String sequence) {
        return sequence.split("\\" + SEP, -1);
    }

    public static String[] getParts(String sequence, int expectedParts) {
        String[] parts = getParts(sequence);
        if (parts.length != expectedParts) {
            throw new SecurityException("Unexpected number of sequence parts");
        }
        return parts;
    }

    private static UserSubject recreateUserSubject(String sequence) {
        UserSubject subject = null;
        if (!sequence.trim().isEmpty()) {
            String[] subjectParts = sequence.split("\\.", -1);
            if (subjectParts.length != 4) {
                throw new SecurityException("Invalid subject");
            }
            subject = new UserSubject(getStringPart(subjectParts[0]), getStringPart(subjectParts[1]));
            subject.setRoles(parseSimpleList(subjectParts[2]));
            subject.setProperties(parseSimpleMap(subjectParts[3]));
        }
        return subject;


    }

    private static void tokenizeUserSubject(StringBuilder state, UserSubject subject) {
        if (subject != null) {
            // 1
            state.append(tokenizeString(subject.getLogin()));
            state.append('.');
            // 2
            state.append(tokenizeString(subject.getId()));
            state.append('.');
            // 3
            state.append(tokenizeList(subject.getRoles()));
            state.append('.');
            // 4
            state.append(tokenizeMap(subject.getProperties()));
        } else {
            state.append(' ');
        }
    }

    /**
     * Writes a single value. A null value is written as a single space, and the separator
     * characters {@code % | . , = [ ] { }} and the space character are percent-encoded so
     * that a value can never be confused with the structure around it.
     */
    public static String tokenizeString(String str) {
        if (str == null) {
            return " ";
        }
        StringBuilder sb = new StringBuilder(str.length());
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if (ESCAPED_CHARS.indexOf(c) >= 0) {
                // all escaped characters are ASCII, so a single byte is enough
                sb.append('%').append(HEX_FORMAT.toHexDigits((byte)c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String unescape(String str) {
        if (str.indexOf('%') < 0) {
            return str;
        }
        StringBuilder sb = new StringBuilder(str.length());
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if (c == '%') {
                if (i + 2 >= str.length()) {
                    throw new SecurityException("Invalid escape sequence");
                }
                try {
                    c = (char)HexFormat.fromHexDigits(str, i + 1, i + 3);
                } catch (NumberFormatException ex) {
                    throw new SecurityException("Invalid escape sequence", ex);
                }
                i += 2;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static String tokenizeList(List<String> list) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String value : list) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(tokenizeString(value));
        }
        return sb.append(']').toString();
    }

    /**
     * Writes a map as {@code {key=value,key=value}}, with each key and value written by
     * {@link #tokenizeString(String)}.
     */
    public static String tokenizeMap(Map<String, String> map) {
        StringBuilder sb = new StringBuilder("{");
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append(tokenizeString(entry.getKey())).append('=').append(tokenizeString(entry.getValue()));
        }
        return sb.append('}').toString();
    }
}
