package com.foodya.backend.application.ports.out;

import com.foodya.backend.application.dto.PaginatedResult;
import com.foodya.backend.domain.value_objects.OrderStatus;
import com.foodya.backend.domain.entities.UserAccount;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface AdminUserPort {

    PaginatedResult<UserAccount> search(String keyword, int page, int size);

    Optional<UserAccount> findById(UUID userId);
    Optional<UserAccount> findByUsername(String username);
    Optional<UserAccount> findByEmail(String email);
    Optional<UserAccount> findByPhoneNumber(String phoneNumber);

    UserAccount save(UserAccount userAccount);

    void delete(UserAccount userAccount);

    boolean hasCustomerOrdersInStatuses(UUID userId, Collection<OrderStatus> statuses);

    boolean hasDriverOrdersInStatuses(UUID userId, Collection<OrderStatus> statuses);

    boolean hasWalletFundsOrOpenWithdrawals(UUID userId);

    boolean hasMerchantOrdersInStatuses(UUID userId, Collection<OrderStatus> statuses);
}
