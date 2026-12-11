import javax.crypto.*;
import javax.crypto.spec.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.util.*;

final class MailCipher {
    private static final SecureRandom RANDOM=new SecureRandom();
    static final int MAX_FRAME=32*1024;
    private final KeyPair keys;

    MailCipher(Path home) throws IOException,GeneralSecurityException {
        Path file=home.resolve("mail-key");
        if(Files.exists(file)){
            List<String> lines=Files.readAllLines(file,StandardCharsets.US_ASCII);
            if(lines.size()!=2)throw new IOException(I18n.t("邮件密钥格式无效"));
            var factory=KeyFactory.getInstance("X25519");
            keys=new KeyPair(publicKey(lines.get(0)),factory.generatePrivate(
                new PKCS8EncodedKeySpec(Base64.getUrlDecoder().decode(lines.get(1)))));
        }else{
            keys=KeyPairGenerator.getInstance("X25519").generateKeyPair();
            String contents=publicText()+"\n"+encode(keys.getPrivate().getEncoded())+"\n";
            PetUpdates.replace(file,contents.getBytes(StandardCharsets.US_ASCII));
        }
    }

    String publicText(){return encode(keys.getPublic().getEncoded());}

    private static String encode(byte[] data){return Base64.getUrlEncoder().withoutPadding().encodeToString(data);}

    static PublicKey publicKey(String text) throws GeneralSecurityException {
        if(text.length()>100)throw new InvalidKeyException();
        return KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(Base64.getUrlDecoder().decode(text)));
    }

    String discoveryTag(String peer,long epoch) throws GeneralSecurityException {
        var agreement=KeyAgreement.getInstance("X25519");
        agreement.init(keys.getPrivate());agreement.doPhase(publicKey(peer),true);
        var mac=Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(agreement.generateSecret(),"HmacSHA256"));
        return encode(Arrays.copyOf(mac.doFinal(("DeskPup discovery "+epoch).getBytes(StandardCharsets.US_ASCII)),16));
    }

    byte[] seal(PublicKey peer,String context,byte[] text) throws GeneralSecurityException {
        byte[] nonce=new byte[12];
        RANDOM.nextBytes(nonce);
        var cipher=cipher(peer,context,nonce,Cipher.ENCRYPT_MODE);
        byte[] encrypted=cipher.doFinal(text);
        byte[] result=Arrays.copyOf(nonce,nonce.length+encrypted.length);
        System.arraycopy(encrypted,0,result,nonce.length,encrypted.length);
        return result;
    }

    byte[] open(PublicKey peer,String context,byte[] frame) throws GeneralSecurityException {
        if(frame.length<28)throw new AEADBadTagException();
        var cipher=cipher(peer,context,Arrays.copyOf(frame,12),Cipher.DECRYPT_MODE);
        return cipher.doFinal(frame,12,frame.length-12);
    }

    private Cipher cipher(PublicKey peer,String context,byte[] nonce,int mode) throws GeneralSecurityException {
        var agreement=KeyAgreement.getInstance("X25519");
        agreement.init(keys.getPrivate());
        agreement.doPhase(peer,true);
        byte[] secret=agreement.generateSecret();
        byte[] label=("DeskPup/mail/v1 "+context).getBytes(StandardCharsets.US_ASCII);
        var hmac=Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec("DeskPup mail v1".getBytes(StandardCharsets.US_ASCII),"HmacSHA256"));
        byte[] extracted=hmac.doFinal(secret);
        hmac.init(new SecretKeySpec(extracted,"HmacSHA256"));
        hmac.update(label);
        byte[] key=hmac.doFinal(new byte[]{1});
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(label);
        return cipher;
    }
}
