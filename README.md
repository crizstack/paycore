# PayCore

API local de pagamentos simulados. Uma chave identifica a cobrança mesmo quando a requisição é repetida.

Versão inicial para demonstração local com dados fictícios. Requer JDK 21.

## Executar

```sh
java PayCore.java
```

Em outro terminal, execute os comandos abaixo. A primeira cobrança retorna 201. A repetição devolve 200 e outro valor para a mesma chave retorna 409. O estorno é integral.

```sh
curl -X POST http://127.0.0.1:8081/charge/pedido1/2500
curl -X POST http://127.0.0.1:8081/charge/pedido1/2500
curl -X POST http://127.0.0.1:8081/charge/pedido1/3000
curl -X POST http://127.0.0.1:8081/refund/pedido1
curl http://127.0.0.1:8081/status/pedido1
```

## Como funciona

O servidor HTTP usa threads virtuais. O método sincronizado serializa as operações em memória. Reiniciar apaga os dados. Valores em centavos, sem integração bancária.

## Verificar

```sh
javac PayCore.java Test.java
java -ea Test
```

## Próxima etapa

Persistir chaves em PostgreSQL com restrição única, adicionar autenticação e entrega assíncrona de webhooks.
