package org.signalscout.app

/**
 * Holds the observations currently shown on the main screen so the map can read
 * them without parceling the whole list. The main activity is the only writer.
 */
object ObservationStore {

    @Volatile
    var items: List<Observation> = emptyList()
        private set

    fun update(observations: List<Observation>) {
        items = observations.toList()
    }
}
