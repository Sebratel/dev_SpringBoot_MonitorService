package br.com.sebratel.monitor.collector;

/** Status e corpo de uma chamada HTTP de coleta. */
record HttpResult(int status, String body) {

    boolean ok() {
        return status / 100 == 2;
    }
}
