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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.annotation.Annotation;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.crypto.SecretKey;

import jakarta.ws.rs.core.MediaType;
import org.apache.cxf.jaxrs.impl.MetadataMap;
import org.apache.cxf.jaxrs.provider.json.JSONProvider;
import org.apache.cxf.rs.security.oauth2.common.AccessTokenRegistration;
import org.apache.cxf.rs.security.oauth2.common.Client;
import org.apache.cxf.rs.security.oauth2.common.OAuthPermission;
import org.apache.cxf.rs.security.oauth2.common.ServerAccessToken;
import org.apache.cxf.rs.security.oauth2.common.UserSubject;
import org.apache.cxf.rs.security.oauth2.grants.code.AuthorizationCodeRegistration;
import org.apache.cxf.rs.security.oauth2.grants.code.ServerAuthorizationCodeGrant;
import org.apache.cxf.rs.security.oauth2.tokens.bearer.BearerAccessToken;
import org.apache.cxf.rs.security.oauth2.tokens.refresh.RefreshToken;
import org.apache.cxf.rt.security.crypto.CryptoUtils;
import org.apache.cxf.rt.security.crypto.KeyProperties;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CryptoUtilsTest {

    private CodeGrantEncryptingDataProvider p;

    @Before
    public void setUp() throws Exception {
        p = new CodeGrantEncryptingDataProvider();
    }

    @After
    public void tearDown() {
        p = null;
    }

    @Test
    public void testEncryptDecryptToken() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();

        // encrypt
        ServerAccessToken token = p.createAccessToken(atr);
        ServerAccessToken token2 = p.getAccessToken(token.getTokenKey());

        // compare tokens
        compareAccessTokens(token, token2);
    }

    @Test
    public void testEncryptDecryptCodeGrant() throws Exception {
        AuthorizationCodeRegistration codeReg = new AuthorizationCodeRegistration();
        codeReg.setAudience("http://bar");
        codeReg.setClient(p.getClient("1"));
        ServerAuthorizationCodeGrant grant = p.createCodeGrant(codeReg);
        ServerAuthorizationCodeGrant grant2 = p.removeCodeGrant(grant.getCode());
        assertEquals("http://bar", grant2.getAudience());
        assertEquals("1", grant2.getClient().getClientId());
    }

    @Test
    public void testBearerTokenCertAndSecretKey() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();
        BearerAccessToken token = p.createAccessTokenInternal(atr);

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        KeyPair keyPair = kpg.generateKeyPair();
        PublicKey publicKey = keyPair.getPublic();
        PrivateKey privateKey = keyPair.getPrivate();

        SecretKey secretKey = CryptoUtils.getSecretKey("AES");
        String encryptedSecretKey = CryptoUtils.encryptSecretKey(secretKey, publicKey);

        String encryptedToken = ModelEncryptionSupport.encryptAccessToken(token, secretKey);
        token.setTokenKey(encryptedToken);
        SecretKey decryptedSecretKey = CryptoUtils.decryptSecretKey(encryptedSecretKey, privateKey);
        ServerAccessToken token2 = ModelEncryptionSupport.decryptAccessToken(p, encryptedToken, decryptedSecretKey);
        // compare tokens
        compareAccessTokens(token, token2);
    }

    @Test
    public void testModelEncryptionDefaultIsNonDeterministic() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();
        BearerAccessToken token = p.createAccessTokenInternal(atr);
        SecretKey secretKey = CryptoUtils.getSecretKey("AES");

        String encrypted1 = ModelEncryptionSupport.encryptAccessToken(token, secretKey);
        String encrypted2 = ModelEncryptionSupport.encryptAccessToken(token, secretKey);
        // AES/GCM with a random IV: encrypting the same token twice must not
        // produce the same ciphertext (the old AES/ECB default was deterministic)
        assertNotEquals(encrypted1, encrypted2);

        token.setTokenKey(encrypted1);
        ServerAccessToken token2 = ModelEncryptionSupport.decryptAccessToken(p, encrypted1, secretKey);
        compareAccessTokens(token, token2);
    }

    @Test(expected = SecurityException.class)
    public void testModelEncryptionDefaultRejectsTamperedToken() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();
        BearerAccessToken token = p.createAccessTokenInternal(atr);
        SecretKey secretKey = CryptoUtils.getSecretKey("AES");

        String encrypted = ModelEncryptionSupport.encryptAccessToken(token, secretKey);
        // flip one character of the ciphertext: authenticated encryption must reject it
        char[] chars = encrypted.toCharArray();
        int pos = chars.length - 2;
        chars[pos] = chars[pos] == 'A' ? 'B' : 'A';
        ModelEncryptionSupport.decryptAccessToken(p, new String(chars), secretKey);
    }

    @Test
    public void testModelEncryptionExplicitLegacyPropertiesRoundTrip() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();
        BearerAccessToken token = p.createAccessTokenInternal(atr);
        SecretKey secretKey = CryptoUtils.getSecretKey("AES");
        KeyProperties legacyProps = new KeyProperties("AES");

        String encrypted = ModelEncryptionSupport.encryptAccessToken(token, secretKey, legacyProps);
        token.setTokenKey(encrypted);
        ServerAccessToken decrypted = ModelEncryptionSupport.decryptAccessToken(
            p, encrypted, secretKey, legacyProps);
        compareAccessTokens(token, decrypted);

        String encodedSecretKey = CryptoUtils.encodeSecretKey(secretKey);
        ServerAccessToken decryptedWithEncodedKey = ModelEncryptionSupport.decryptAccessToken(
            p, encrypted, encodedSecretKey, legacyProps);
        compareAccessTokens(token, decryptedWithEncodedKey);
    }

    @Test
    public void testSubjectWithSeparatorCharactersRoundTrip() throws Exception {
        String[] logins = {"admin.x", "u@example.com", "bob. .[admin]", "a|b", "100%", "c=d,e{f}", " ", ""};
        for (String login : logins) {
            AccessTokenRegistration atr = prepareTokenRegistration();
            UserSubject subject = new UserSubject(login, "id.1|2");
            subject.setRoles(Arrays.asList("role,1", "role.2"));
            subject.setProperties(Collections.singletonMap("k=1", "v,2"));
            atr.setSubject(subject);

            ServerAccessToken token = p.createAccessToken(atr);
            ServerAccessToken token2 = p.getAccessToken(token.getTokenKey());

            assertEquals(login, token2.getSubject().getLogin());
            assertEquals("id.1|2", token2.getSubject().getId());
            assertEquals(Arrays.asList("role,1", "role.2"), token2.getSubject().getRoles());
            assertEquals(Collections.singletonMap("k=1", "v,2"), token2.getSubject().getProperties());
        }
    }

    @Test
    public void testCodeGrantChallengeCannotReplaceSubject() throws Exception {
        Client c = p.getClient("1");
        ServerAuthorizationCodeGrant grant = new ServerAuthorizationCodeGrant(c, "code", 60, 100);
        grant.setSubject(new UserSubject("alice", "aliceId"));
        grant.setClientCodeChallenge("x|[]|admin. .[admin].{}|{}");
        grant.setRedirectUri("https://client/cb?a=1&b=%20,|");
        grant.setApprovedScopes(Arrays.asList("read", "a,b"));

        String encrypted = ModelEncryptionSupport.encryptCodeGrant(grant, p.key);
        ServerAuthorizationCodeGrant grant2 = ModelEncryptionSupport.decryptCodeGrant(p, encrypted, p.key);

        assertEquals("alice", grant2.getSubject().getLogin());
        assertEquals("aliceId", grant2.getSubject().getId());
        assertTrue(grant2.getSubject().getRoles().isEmpty());
        assertEquals("x|[]|admin. .[admin].{}|{}", grant2.getClientCodeChallenge());
        assertEquals("https://client/cb?a=1&b=%20,|", grant2.getRedirectUri());
        assertEquals(Arrays.asList("read", "a,b"), grant2.getApprovedScopes());
        assertTrue(grant2.getExtraProperties().isEmpty());
    }

    @Test
    public void testClientWithSeparatorCharactersRoundTrip() throws Exception {
        Client c = new Client("client.1", "secret|x", true, "My App, v1", "https://app/?q=%41");
        c.setRedirectUris(Arrays.asList("https://app/cb?a=1,2", "https://app/cb2"));
        c.setRegisteredScopes(Arrays.asList("read", "write"));
        c.setProperties(Collections.singletonMap("key", "a=b"));
        c.setSubject(new UserSubject("owner.name", "ownerId"));

        Client c2 = ModelEncryptionSupport.decryptClient(ModelEncryptionSupport.encryptClient(c, p.key), p.key);

        assertEquals("client.1", c2.getClientId());
        assertEquals("secret|x", c2.getClientSecret());
        assertEquals("My App, v1", c2.getApplicationName());
        assertEquals("https://app/?q=%41", c2.getApplicationWebUri());
        assertEquals(Arrays.asList("https://app/cb?a=1,2", "https://app/cb2"), c2.getRedirectUris());
        assertEquals(Arrays.asList("read", "write"), c2.getRegisteredScopes());
        assertEquals(Collections.singletonMap("key", "a=b"), c2.getProperties());
        assertEquals("owner.name", c2.getSubject().getLogin());
    }

    @Test
    public void testMultiplePermissionsRoundTrip() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();
        BearerAccessToken token = p.createAccessTokenInternal(atr);
        OAuthPermission read = new OAuthPermission("read", "read. permission");
        read.setHttpVerbs(Collections.singletonList("GET"));
        OAuthPermission write = new OAuthPermission("write", "write permission");
        write.setDefaultPermission(true);
        write.setUris(Arrays.asList("/a", "/b,c"));
        token.setScopes(Arrays.asList(read, write));

        String encrypted = ModelEncryptionSupport.encryptAccessToken(token, p.key);
        List<OAuthPermission> perms = ModelEncryptionSupport.decryptAccessToken(p, encrypted, p.key).getScopes();

        assertEquals(2, perms.size());
        assertEquals("read", perms.get(0).getPermission());
        assertEquals("read. permission", perms.get(0).getDescription());
        assertEquals(Collections.singletonList("GET"), perms.get(0).getHttpVerbs());
        assertEquals("write", perms.get(1).getPermission());
        assertTrue(perms.get(1).isDefaultPermission());
        assertEquals(Arrays.asList("/a", "/b,c"), perms.get(1).getUris());
    }

    @Test
    public void testTokenizeString() {
        assertEquals("admin%2Ex", ModelEncryptionSupport.tokenizeString("admin.x"));
        assertEquals("%25%7C%2E%2C%3D%5B%5D%7B%7D%20", ModelEncryptionSupport.tokenizeString("%|.,=[]{} "));
        assertEquals(" ", ModelEncryptionSupport.tokenizeString(null));
        assertNull(ModelEncryptionSupport.getStringPart(" "));
        assertEquals("%|.,=[]{} ", ModelEncryptionSupport.getStringPart("%25%7C%2E%2C%3D%5B%5D%7B%7D%20"));
    }

    @Test(expected = SecurityException.class)
    public void testInvalidEscapeSequenceIsRejected() {
        ModelEncryptionSupport.getStringPart("admin%2");
    }

    @Test(expected = SecurityException.class)
    public void testUnexpectedPartCountIsRejected() {
        ModelEncryptionSupport.recreateCodeGrant(p, "1|code|60|100| | | |[]|alice.aliceId.[].{}|{}|extra");
    }

    @Test(expected = SecurityException.class)
    public void testInvalidSubjectIsRejected() {
        ModelEncryptionSupport.recreateCodeGrant(p, "1|code|60|100| | | |[]|admin.x.aliceId.[].{}|{}");
    }

    @Test
    public void testBearerTokenJSON() throws Exception {
        AccessTokenRegistration atr = prepareTokenRegistration();

        BearerAccessToken token = p.createAccessTokenInternal(atr);
        JSONProvider<BearerAccessToken> jsonp = new JSONProvider<>();
        jsonp.setMarshallAsJaxbElement(true);
        jsonp.setUnmarshallAsJaxbElement(true);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        jsonp.writeTo(token, BearerAccessToken.class, new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                      new MetadataMap<String, Object>(), bos);

        String encrypted = CryptoUtils.encryptSequence(bos.toString(), p.key);
        String decrypted = CryptoUtils.decryptSequence(encrypted, p.key);
        ServerAccessToken token2 = jsonp.readFrom(BearerAccessToken.class, BearerAccessToken.class,
                                                  new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                                                  new MetadataMap<String, String>(),
                                                  new ByteArrayInputStream(decrypted.getBytes()));

        // compare tokens
        compareAccessTokens(token, token2);
    }

    @Test
    public void testBearerTokenJSONCertificate() throws Exception {
        if ("IBM Corporation".equals(System.getProperty("java.vendor"))) {
            return;
        }
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        KeyPair keyPair = kpg.generateKeyPair();
        PublicKey publicKey = keyPair.getPublic();
        PrivateKey privateKey = keyPair.getPrivate();

        AccessTokenRegistration atr = prepareTokenRegistration();

        BearerAccessToken token = p.createAccessTokenInternal(atr);
        JSONProvider<BearerAccessToken> jsonp = new JSONProvider<>();
        jsonp.setMarshallAsJaxbElement(true);
        jsonp.setUnmarshallAsJaxbElement(true);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        jsonp.writeTo(token, BearerAccessToken.class, new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                      new MetadataMap<String, Object>(), bos);

        KeyProperties props1 = new KeyProperties(publicKey.getAlgorithm());
        String encrypted = CryptoUtils.encryptSequence(bos.toString(), publicKey, props1);
        KeyProperties props2 = new KeyProperties(privateKey.getAlgorithm());
        String decrypted = CryptoUtils.decryptSequence(encrypted, privateKey, props2);
        ServerAccessToken token2 = jsonp.readFrom(BearerAccessToken.class, BearerAccessToken.class,
                                                  new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                                                  new MetadataMap<String, String>(),
                                                  new ByteArrayInputStream(decrypted.getBytes()));

        // compare tokens
        compareAccessTokens(token, token2);
    }

    @Test
    public void testClientJSON() throws Exception {
        Client c = new Client("client", "secret", true);
        c.setSubject(new UserSubject("subject", "id"));
        JSONProvider<Client> jsonp = new JSONProvider<>();
        jsonp.setMarshallAsJaxbElement(true);
        jsonp.setUnmarshallAsJaxbElement(true);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        jsonp.writeTo(c, Client.class, new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                      new MetadataMap<String, Object>(), bos);
        String encrypted = CryptoUtils.encryptSequence(bos.toString(), p.key);
        String decrypted = CryptoUtils.decryptSequence(encrypted, p.key);
        Client c2 = jsonp.readFrom(Client.class, Client.class,
                                                  new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                                                  new MetadataMap<String, String>(),
                                                  new ByteArrayInputStream(decrypted.getBytes()));

        assertEquals(c.getClientId(), c2.getClientId());
        assertEquals(c.getClientSecret(), c2.getClientSecret());
        assertTrue(c2.isConfidential());
        assertEquals("subject", c2.getSubject().getLogin());
        assertEquals("id", c2.getSubject().getId());
    }


    @Test
    public void testCodeGrantJSON() throws Exception {
        Client c = new Client("client", "secret", true);
        ServerAuthorizationCodeGrant grant = new ServerAuthorizationCodeGrant(c, "code", 1, 2);
        JSONProvider<ServerAuthorizationCodeGrant> jsonp = new JSONProvider<>();
        jsonp.setMarshallAsJaxbElement(true);
        jsonp.setUnmarshallAsJaxbElement(true);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        jsonp.writeTo(grant, ServerAuthorizationCodeGrant.class, new Annotation[]{},
                      MediaType.APPLICATION_JSON_TYPE,
                      new MetadataMap<String, Object>(), bos);

        String encrypted = CryptoUtils.encryptSequence(bos.toString(), p.key);
        String decrypted = CryptoUtils.decryptSequence(encrypted, p.key);
        ServerAuthorizationCodeGrant grant2 = jsonp.readFrom(ServerAuthorizationCodeGrant.class,
                                                             Client.class,
                                                  new Annotation[]{}, MediaType.APPLICATION_JSON_TYPE,
                                                  new MetadataMap<String, String>(),
                                                  new ByteArrayInputStream(decrypted.getBytes()));
        assertEquals("code", grant2.getCode());
        assertEquals(1, grant2.getExpiresIn());
        assertEquals(2, grant2.getIssuedAt());
    }

    private void compareAccessTokens(ServerAccessToken token, ServerAccessToken token2) {
        assertEquals(token.getTokenKey(), token2.getTokenKey());
        assertEquals(token.getTokenType(), token2.getTokenType());
        assertEquals(token.getIssuedAt(), token2.getIssuedAt());
        assertEquals(token.getExpiresIn(), token2.getExpiresIn());
        Client regClient1 = token.getClient();
        Client regClient2 = token2.getClient();
        assertEquals(regClient1.getClientId(), regClient2.getClientId());
        assertNull(regClient2.getApplicationDescription());
        UserSubject endUser1 = token.getSubject();
        UserSubject endUser2 = token2.getSubject();
        assertEquals(endUser1.getLogin(), endUser2.getLogin());
        assertEquals(endUser1.getId(), endUser2.getId());
        assertEquals(endUser1.getRoles(), endUser2.getRoles());

        assertEquals(token.getRefreshToken(), token2.getRefreshToken());
        assertEquals(token.getAudiences(), token2.getAudiences());
        assertEquals(token.getGrantType(), token2.getGrantType());
        assertEquals(token.getParameters(), token2.getParameters());

        List<OAuthPermission> permissions = token.getScopes();
        List<OAuthPermission> permissions2 = token2.getScopes();
        assertEquals(1, permissions.size());
        assertEquals(1, permissions2.size());
        OAuthPermission perm1 = permissions.get(0);
        OAuthPermission perm2 = permissions2.get(0);
        assertEquals(perm1.getPermission(), perm2.getPermission());
        assertEquals(perm1.getDescription(), perm2.getDescription());

        RefreshToken refreshToken =
            ModelEncryptionSupport.decryptRefreshToken(p, token2.getRefreshToken(), p.key);
        assertEquals(1200L, refreshToken.getExpiresIn());
    }

    private AccessTokenRegistration prepareTokenRegistration() {
        AccessTokenRegistration atr = new AccessTokenRegistration();
        Client regClient = p.getClient("1");
        atr.setClient(regClient);
        atr.setGrantType("code");
        atr.setAudiences(Collections.singletonList("http://localhost"));
        UserSubject endUser = new UserSubject("Barry", "BarryId");
        atr.setSubject(endUser);
        endUser.setRoles(Collections.singletonList("role1"));
        return atr;
    }

// TODO: remove once the wiki documentation is updated
//  KeyStore keyStore = loadKeyStore();
//  Certificate cert = keyStore.getCertificate("alice");
//  PublicKey publicKey = cert.getPublicKey();
//  KeyStore.PrivateKeyEntry pkEntry = (KeyStore.PrivateKeyEntry)
//      keyStore.getEntry("alice", new KeyStore.PasswordProtection(
//           new char[]{'p', 'a', 's', 's', 'w', 'o', 'r', 'd'}));
//  PrivateKey privateKey = pkEntry.getPrivateKey();


//    private KeyStore loadKeyStore() throws Exception {
//        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
//        InputStream is = this.getClass().getResourceAsStream("alice.jks");
//        ks.load(is, new char[]{'p', 'a', 's', 's', 'w', 'o', 'r', 'd'});
//        return ks;
//    }
}