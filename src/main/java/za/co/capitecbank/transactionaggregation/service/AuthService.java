package za.co.capitecbank.transactionaggregation.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import za.co.capitecbank.transactionaggregation.config.properties.JwtProperties;
import za.co.capitecbank.transactionaggregation.controller.model.TokenRequest;
import za.co.capitecbank.transactionaggregation.controller.model.TokenResponse;
import za.co.capitecbank.transactionaggregation.domain.User;
import za.co.capitecbank.transactionaggregation.repository.UserRepository;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProperties;

    public TokenResponse issueToken(TokenRequest request) {
        User user = userRepository
                .findByUsername(request.getUsername())
                .filter(User::isEnabled)
                .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid credentials");
        }

        Instant now = Instant.now();
        Instant expiry = now.plus(jwtProperties.getExpiryHours(), ChronoUnit.HOURS);

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("transaction-aggregation-api")
                .issuedAt(now)
                .expiresAt(expiry)
                .subject(user.getUsername())
                .claim("role", user.getRole())
                .build();

        String token = jwtEncoder
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(() -> "HS256").build(), claims))
                .getTokenValue();

        return TokenResponse.builder()
                .token(token)
                .expiresIn(jwtProperties.getExpiryHours() * 3600L)
                .build();
    }
}
