package com.ld.dms.tenant.application;

import com.ld.dms.tenant.infrastructure.security.LoginAttemptService;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class LoginAttemptFacadeImplTest {

    @Test
    void delegatesAllOperationsToLoginAttemptService() {
        LoginAttemptService service = mock(LoginAttemptService.class);
        LoginAttemptFacadeImpl facade = new LoginAttemptFacadeImpl(service);

        facade.checkNotLocked("distributor", 9L, "mobile");
        facade.recordFailure("distributor", 9L, "mobile");
        facade.clearFailures("distributor", 9L, "mobile");

        verify(service).checkNotLocked("distributor", 9L, "mobile");
        verify(service).recordFailure("distributor", 9L, "mobile");
        verify(service).clearFailures("distributor", 9L, "mobile");
    }
}
