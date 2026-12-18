# Segurança

Para relatar uma falha, **não abra uma issue pública**. Use **Security › Report a vulnerability** neste repositório, com a versão do app e como reproduzir.

O que mais importa aqui: o pareamento com o PC, o armazenamento seguro das chaves no celular (`SecureStore.kt`) e a biometria/PIN do Controle. O app nunca deve receber nem guardar senhas do WR Cofre.

A chave de assinatura do app (`*.jks`, `keystore.properties`) nunca é versionada.
