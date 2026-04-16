package za.co.capitecbank.transactionaggregation.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import za.co.capitecbank.transactionaggregation.domain.Transaction;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {
    List<Transaction> findByAccountIdIn(Collection<UUID> accountIds);
}
