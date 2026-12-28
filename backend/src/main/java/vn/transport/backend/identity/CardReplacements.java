package vn.transport.backend.identity;

import java.util.UUID;

/** Retired request shape, retained only to reject old clients with an explicit migration message. */
@Deprecated
public final class CardReplacements {
    private CardReplacements(){}
    public record Request(UUID id,String expectedCardHandle,String cardCode,String reason,boolean ownershipVerified){}
}
