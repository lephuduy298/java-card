package vn.transport.backend.identity;

import vn.transport.backend.issuance.IssuanceFailure;

/** Canonical Vietnamese mobile login, shared by issuance, maintenance and accounts. */
public final class PhoneNumbers {
    private PhoneNumbers() {}
    public static String optional(String input) {
        if(input==null||input.isBlank())return null;
        String number=input.trim().replace(" ","").replace("-","").replace(".","");
        if(number.startsWith("+84"))number="0"+number.substring(3);
        if(!number.matches("0[35789][0-9]{8}"))
            throw new IssuanceFailure(400,"INVALID_PHONE","Nhập số di động Việt Nam hợp lệ, dạng 0xxxxxxxxx hoặc +84xxxxxxxxx.");
        return number;
    }
    public static String required(String input) {
        String number=optional(input);
        if(number==null)throw new IssuanceFailure(400,"PHONE_REQUIRED","Vui lòng nhập số điện thoại.");
        return number;
    }
    public static String login(String input) {
        if(input!=null&&(input.trim().startsWith("+84")||input.trim().matches("0[0-9 .-]+")))return required(input);
        return input==null?"":input.trim();
    }
}
