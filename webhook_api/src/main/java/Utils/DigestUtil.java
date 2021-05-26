package Utils;

import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class DigestUtil {

    @SuppressWarnings("unused")
    public static String calculateMD5(String s) {
        MessageDigest md;
        String digest = null;
        try {
            //noinspection HardCodedStringLiteral
            md = MessageDigest.getInstance("MD5");

            @SuppressWarnings("HardCodedStringLiteral")
            byte[] hash = md.digest(s.getBytes("UTF-8")); //converting byte array to Hexadecimal String
            StringBuilder sb = new StringBuilder(2*hash.length);

            for(byte b : hash){
                //noinspection HardCodedStringLiteral
                sb.append(String.format("%02x", b&0xff));
            }

            digest = sb.toString();

        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
        } catch (UnsupportedEncodingException e) {
            e.printStackTrace();
        }

        return digest;
    }
}