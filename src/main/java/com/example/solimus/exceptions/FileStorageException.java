package com.example.solimus.exceptions;

/**
 * Stockage de fichiers (MinIO) injoignable ou mal configuré → 503 avec un message clair,
 * au lieu d'une erreur 500 générique. Le détail technique reste dans les logs serveur.
 */
public class FileStorageException extends RuntimeException {
    public FileStorageException(String technicalMessage, Throwable cause) {
        super(technicalMessage, cause);
    }
}
