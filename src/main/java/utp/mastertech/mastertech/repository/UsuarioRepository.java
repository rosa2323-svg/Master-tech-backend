    package utp.mastertech.mastertech.repository;

    import org.springframework.data.jpa.repository.JpaRepository;
    import utp.mastertech.mastertech.model.Usuario;
    import java.util.Optional;
    import org.springframework.data.jpa.repository.Query;
    import org.springframework.data.repository.query.Param;
    import java.time.LocalDateTime;
    import java.util.List;

    public interface UsuarioRepository extends JpaRepository<Usuario, Long> {
        Optional<Usuario> findByEmail(String email);
        Optional<Usuario> findByDni(String dni);
        Optional<Usuario> findByNumeroTelefono(String numeroTelefono);

        @Query(value = """
            SELECT CAST(u.fecha_registro AS date) AS dia,
                   COUNT(*)                       AS total
            FROM usuarios u
            WHERE u.fecha_registro >= :desde
              AND u.fecha_registro <  :hasta
            GROUP BY 1
            ORDER BY 1
            """, nativeQuery = true)
        List<ConteoDiaProjection> registrosPorDia(@Param("desde") LocalDateTime desde,
                                                  @Param("hasta") LocalDateTime hasta);
    }