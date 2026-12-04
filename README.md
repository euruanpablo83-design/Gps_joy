# GPS Joystick

Primeira versão experimental de um joystick Android flutuante com provedor de localização de teste.

## Build
O GitHub Actions compila o APK de depuração em cada push para `main`. O arquivo fica nos artefatos da execução.

## Configuração no Android
1. Instale o APK.
2. Conceda a permissão de exibir sobre outros apps.
3. Nas Opções do desenvolvedor, selecione GPS Joystick como app de local fictício.
4. Informe coordenadas iniciais e ative o joystick.
5. Mantenha pressionado o controle para encerrar o serviço.

A localização simulada é uma função de desenvolvedor do Android. Aplicativos podem detectar e bloquear localizações de teste; este projeto não tenta contornar mecanismos de integridade ou anti-cheat.
